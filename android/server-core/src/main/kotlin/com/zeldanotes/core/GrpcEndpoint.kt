package com.zeldanotes.core

import io.grpc.InsecureServerCredentials
import io.grpc.Metadata
import io.grpc.MethodDescriptor
import io.grpc.Server
import io.grpc.ServerCall
import io.grpc.ServerCallHandler
import io.grpc.ServerInterceptor
import io.grpc.ServerMethodDefinition
import io.grpc.ServerServiceDefinition
import io.grpc.Status
import io.grpc.okhttp.OkHttpServerBuilder
import io.grpc.stub.ServerCallStreamObserver
import io.grpc.stub.ServerCalls
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * gRPC(h2c) endpoint built on grpc-java's Android-friendly OkHttp transport.
 * Methods use raw byte[] marshallers because the game has no protobuf descriptors.
 */
class GrpcEndpoint(
    private val core: ZeldaCore,
    private val port: Int,
    private val log: (String) -> Unit = {}
) {
    private var server: Server? = null
    private var executor: ExecutorService? = null
    @Volatile var running: Boolean = false
        private set

    private object ByteMarshaller : MethodDescriptor.Marshaller<ByteArray> {
        override fun stream(value: ByteArray): InputStream = ByteArrayInputStream(value)
        override fun parse(stream: InputStream): ByteArray = stream.readBytes()
    }

    private fun method(service: String, name: String, type: MethodDescriptor.MethodType): MethodDescriptor<ByteArray, ByteArray> =
        MethodDescriptor.newBuilder<ByteArray, ByteArray>()
            .setType(type)
            .setFullMethodName(MethodDescriptor.generateFullMethodName(service, name))
            .setRequestMarshaller(ByteMarshaller)
            .setResponseMarshaller(ByteMarshaller)
            .build()

    private fun unary(full: String, service: String, name: String): ServerMethodDefinition<ByteArray, ByteArray> =
        ServerMethodDefinition.create(method(service, name, MethodDescriptor.MethodType.UNARY),
            ServerCalls.asyncUnaryCall { req, obs ->
                try {
                    obs.onNext(core.handleUnary(full, req))
                    obs.onCompleted()
                } catch (e: StatusException) {
                    obs.onError(Status.fromCode(e.code).withDescription(e.detail).asRuntimeException())
                } catch (e: Exception) {
                    obs.onError(Status.INTERNAL.withDescription(e.message ?: "server error").asRuntimeException())
                }
            })

    private fun serverStream(full: String, service: String, name: String): ServerMethodDefinition<ByteArray, ByteArray> =
        ServerMethodDefinition.create(method(service, name, MethodDescriptor.MethodType.SERVER_STREAMING),
            ServerCalls.asyncServerStreamingCall { req, obs ->
                val out = obs as ServerCallStreamObserver<ByteArray>
                if (full == "/nn.npln.messaging.v1.Messaging/RecvMessage") {
                    val t = Thread({
                        try {
                            core.handleRecvMessage(req, { item ->
                                if (!out.isCancelled) {
                                    try { out.onNext(item) } catch (_: Exception) {}
                                }
                            }, { out.isCancelled })
                            if (!out.isCancelled) {
                                try { out.onCompleted() } catch (_: Exception) {}
                            }
                        } catch (e: StatusException) {
                            if (!out.isCancelled) try { out.onError(Status.fromCode(e.code).withDescription(e.detail).asRuntimeException()) } catch (_: Exception) {}
                        } catch (e: Exception) {
                            if (!out.isCancelled) try { out.onError(Status.INTERNAL.withDescription(e.message ?: "server error").asRuntimeException()) } catch (_: Exception) {}
                        }
                    }, "zelda-recv-message")
                    t.isDaemon = true
                    t.start()
                } else {
                    try {
                        val items = core.handleServerStream(full, req)
                        for (b in items) {
                            if (out.isCancelled) return@asyncServerStreamingCall
                            out.onNext(b)
                        }
                        out.onCompleted()
                    } catch (e: StatusException) {
                        out.onError(Status.fromCode(e.code).withDescription(e.detail).asRuntimeException())
                    } catch (e: Exception) {
                        out.onError(Status.INTERNAL.withDescription(e.message ?: "server error").asRuntimeException())
                    }
                }
            })

    private fun service(name: String, methods: List<Triple<String, String, Boolean>>): ServerServiceDefinition {
        val b = ServerServiceDefinition.builder(name)
        for ((mName, type, stream) in methods) {
            val full = "/$name/$mName"
            b.addMethod(if (stream) serverStream(full, name, mName) else unary(full, name, mName))
        }
        return b.build()
    }

    private val definitions: List<ServerServiceDefinition> by lazy {
        listOf(
            service("nn.npln.auth.v1.Auth", listOf(
                Triple("IssuePrearrangedUserToken", "u", false),
                Triple("IssueToken", "u", false),
                Triple("RefreshToken", "u", false),
                Triple("ValidateToken", "u", false)
            )),
            service("nn.npln.appconfig.v1.Appconfig", listOf(
                Triple("FindApplicationConfig", "u", false)
            )),
            service("nn.npln.messaging.v1.Messaging", listOf(
                Triple("SendMessage", "u", false),
                Triple("SendAck", "u", false),
                Triple("RecvMessage", "s", true)
            )),
            service("nn.npln.ugcstore.v1.Ugcstore", listOf(
                Triple("GetDocument", "u", false),
                Triple("CommitDocuments", "u", false),
                Triple("IssueUploadUri", "u", false),
                Triple("BulkGetDocuments", "s", true),
                Triple("RunQuery", "s", true)
            )),
            service("nn.npln.leaderboard.v1.LeaderboardService", listOf(
                Triple("RegisterScore", "u", false)
            ))
        )
    }

    @Synchronized
    fun start() {
        if (running) return
        val ex = Executors.newCachedThreadPool { r -> Thread(r, "zelda-grpc").apply { isDaemon = true } }
        executor = ex
        val interceptor = object : ServerInterceptor {
            override fun <ReqT, RespT> interceptCall(call: ServerCall<ReqT, RespT>, headers: Metadata,
                                                     next: ServerCallHandler<ReqT, RespT>): ServerCall.Listener<ReqT> {
                core.markMethodSeen("/" + call.methodDescriptor.fullMethodName)
                return next.startCall(call, headers)
            }
        }
        val builder = OkHttpServerBuilder.forPort(port, InsecureServerCredentials.create())
            .executor(ex)
            .maxInboundMessageSize(64 shl 20)
            .permitKeepAliveWithoutCalls(true)
            .permitKeepAliveTime(10, TimeUnit.SECONDS)
            .intercept(interceptor)
        for (d in definitions) builder.addService(d)
        val s = builder.build().start()
        server = s
        running = true
        log("gRPC(h2c) listening on 0.0.0.0:$port")
    }

    @Synchronized
    fun stop() {
        running = false
        try { server?.shutdown() } catch (_: Exception) {}
        try { server?.awaitTermination(2, TimeUnit.SECONDS) } catch (_: Exception) {}
        server = null
        try { executor?.shutdownNow() } catch (_: Exception) {}
        executor = null
        log("gRPC stopped")
    }

    fun isRunning(): Boolean = running
}
