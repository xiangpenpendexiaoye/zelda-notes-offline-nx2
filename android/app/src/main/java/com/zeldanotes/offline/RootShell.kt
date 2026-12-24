package com.zeldanotes.offline

import java.util.concurrent.TimeUnit

object RootShell {
    data class Result(val started: Boolean, val exitCode: Int, val output: String, val timedOut: Boolean) {
        val ok: Boolean get() = started && exitCode == 0
    }

    fun run(cmd: String, timeoutSec: Long = 25): Result {
        return try {
            val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
            val sb = StringBuilder()
            val reader = Thread {
                try {
                    p.inputStream.bufferedReader(Charsets.UTF_8).use { br ->
                        var line: String? = br.readLine()
                        while (line != null) {
                            if (sb.length < 65536) sb.append(line).append('\n')
                            line = br.readLine()
                        }
                    }
                } catch (_: Exception) {
                }
            }
            reader.isDaemon = true
            reader.start()
            val done = p.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!done) {
                try { p.destroyForcibly() } catch (_: Exception) {}
                reader.join(800)
                return Result(true, -1, sb.toString(), true)
            }
            reader.join(800)
            Result(true, p.exitValue(), sb.toString(), false)
        } catch (e: Exception) {
            Result(false, -1, e.message ?: e.javaClass.simpleName, false)
        }
    }

    fun checkRoot(): Boolean {
        val r = run("id", 30)
        return r.started && !r.timedOut && r.output.contains("uid=0")
    }

    private val IPT_CHECK = """
if iptables -w -t nat -L >/dev/null 2>&1; then
  IPT="iptables -w"
else
  IPT="iptables"
fi
""".trim()

    fun applyRedirect(ip: String): Result {
        val script = """
${IPT_CHECK.trim()}
${'$'}IPT -t nat -D PREROUTING -j ZELDA_NOTES 2>/dev/null
${'$'}IPT -t nat -F ZELDA_NOTES 2>/dev/null
${'$'}IPT -t nat -X ZELDA_NOTES 2>/dev/null
${'$'}IPT -t nat -N ZELDA_NOTES || { echo ZELDA_REDIRECT_ERR:create; exit 10; }
${'$'}IPT -t nat -A ZELDA_NOTES -d $ip/32 -p udp --dport 53 -j REDIRECT --to-ports 15553 || { echo ZELDA_REDIRECT_ERR:udp53; exit 11; }
${'$'}IPT -t nat -A ZELDA_NOTES -d $ip/32 -p tcp --dport 53 -j REDIRECT --to-ports 15553 || { echo ZELDA_REDIRECT_ERR:tcp53; exit 12; }
${'$'}IPT -t nat -A ZELDA_NOTES -d $ip/32 -p tcp --dport 80 -j REDIRECT --to-ports 15580 || { echo ZELDA_REDIRECT_ERR:tcp80; exit 13; }
${'$'}IPT -t nat -I PREROUTING 1 -j ZELDA_NOTES || { echo ZELDA_REDIRECT_ERR:jump; exit 14; }
${'$'}IPT -t nat -S ZELDA_NOTES || { echo ZELDA_REDIRECT_ERR:verify; exit 15; }
echo ZELDA_REDIRECT_OK
""".trimIndent()
        return run(script, 25)
    }

    fun clearRedirect(): Result {
        val script = """
${IPT_CHECK.trim()}
${'$'}IPT -t nat -D PREROUTING -j ZELDA_NOTES 2>/dev/null
${'$'}IPT -t nat -F ZELDA_NOTES 2>/dev/null
${'$'}IPT -t nat -X ZELDA_NOTES 2>/dev/null
echo ZELDA_REDIRECT_CLEARED
""".trimIndent()
        return run(script, 15)
    }
}
