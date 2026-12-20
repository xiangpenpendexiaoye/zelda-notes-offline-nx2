# 90dns

Nintendo Switch DNS setup with BIND9/dnsmasq and nginx for blocking (hopefully) all Nintendo servers.

This is mostly for use with ftpd/sys-ftpd, hb-appstore and various updaters etc.

As it blocks Nintendo servers, eshop, updates, telemetry, social feature and online play will not work. It also blocks Sony servers.

Is gitlab giving you "rate limited" errors? They've been annoying about that lately. Go to https://a.gitlab.io/90dns/ if that happens.

## Prebuilt setup

There's public instances hosted at:

- `163.172.141.219` (France)
- `207.246.121.77` (USA)

See "Usage on Switch" for how to use these.

**If you live in NA or SA, then use the USA one as primary and France one as secondary. If you live anywhere else, then use France one as primary and USA one as secondary.** This isn't necessary, but it might help make things be a bit faster.

## Usage on Switch

- Optional, but recommended: Do tests on your PC first to see if your ISP hijacks DNS (I've seen multiple reports of this so far)
- Go to System Settings on main menu
- Go to Internet tab
- Open Internet Settings
- Open Manual Setup and set up your network name, SSID and Security. You can also click your wifi, enter the password wrong but with at least 8 characters (e.g. "12345678"), then click details to get an option to open the network settings.
- Set DNS Settings to manual, and set DNS options to either the IPs provided above (set both primary and secondary) or your own server's IP (see below for setup instructions)
- On Switch 2: Disable IPv6. There's a toggle for this within the network settings.
- Save
- Restart your switch, then connect to wifi.

If you did everything correctly, you should be on 90DNS. Make sure to test DNS connectivity within the console if you haven't done it on PC before setting up 90dns, see below.

### Testing DNS connectivity

You can test if you're connected to DNS on your PC and on your switch (though it's much safer on a PC, from a ban standpoint). If the tests fail, then you probably need to set up a DNS server yourself, see [the self-host guide](SELFHOST.md).

#### On PC

You only need to do one of these, not all of them.

**Easy manual method:** Set your DNS to one of the IPs provided above and open [90dns.test](http://90dns.test). If you see a screen like [this](https://elixi.re/i/fnju.png), then you're connected successfully. If not, then something is blocking the DNS connection.

**Python script:** Download [90dnstester.py](https://gitlab.com/a/90dns/raw/master/tester/90dnstester.py) and run it with [uv](https://docs.astral.sh/uv/) (`uv run 90dnstester.py`), which takes care of Python and dnspython for you. Without uv, install Python 3.8 or newer and dnspython (`pip install dnspython`), then run `python3 90dnstester.py`. It'll test the DNS automatically and tell you if it's safe or not.

**Windows app:** Download and run [90dnstester.exe](https://r2.a3.pm/90dns/90dnstester.exe) ([source](tester/windows/)). Make sure you test the same network your console will use.

**Android app:** Download and install [90dnstester.apk](https://r2.a3.pm/90dns/90dnstester.apk) ([source](tester/android/)). It runs the same tests as the Python script and shows which Wi-Fi network you're on, so you should check the network your console will use.

**Old manual method:** On your PC you can set your DNS to one of the IPs provided above and try pinging the IPs (`ping example.nintendo.com`). Also on linux (and also mac?), you can use dig or drill with `drill example.nintendo.com`/`dig example.nintendo.com`. If you see 127.0.0.1, then you're connected properly.

#### On Switch 2, manually

Go to System Settings -> Internet -> Test Connection.

If you get 2160-8007, you've successfully connected to 90DNS. Error [2160-8051](https://www.nintendo.com/en-gb/Support/Troubleshooting/Error-Code-2160-8051-1506159.html) has also been seen on a Switch 2 on firmwares 20.1.5 and 23.0.1.

If it succeeds, turn on airplane mode immediately. You may want to figure out what your ISP is doing (e.g. try disabling any ISP-level parental control), or follow self-hosting guide below.

If you suspect your console downloaded a system update (see "System", last option in system settings, the check for updates button may have text below about pending updates):
- Power off your Switch 2 (not reboot, very important)
- Boot into recovery (maintenance) mode by holding both volume buttons and the power button at the same time, [see this Nintendo guide if you need a visual guide on how to do so](https://www.nintendo.com/en-gb/Support/Troubleshooting/How-to-Restore-the-Nintendo-Switch-Console-to-Factory-Settings-while-in-Recovery-Mode-1984303.html) (or [this one if you want to make sure it works on Switch 2](https://www.nintendo.com/en-gb/Support/Troubleshooting/How-to-Restore-a-Nintendo-Switch-2-Console-to-Factory-Settings-Without-Deleting-Save-Data-2843801.html)) (don't follow the factory reset part of that link)
- When you're in the recovery (maintenance) mode (you'll know from the menu asking you if you want to factory reset, etc), simply hold power button again, then reboot. This will have deleted the pending update.

#### On Switch 1

##### Via homebrew

You can use [this homebrew by Nexrem](https://github.com/meganukebmp/Switch_90DNS_tester/).

##### Manually

On your Switch, you can try to go to eshop.

- If you get 2811-1007 error then you're successfully using 90DNS
- If you successfully connect to eshop then you're not using 90DNS
- If you get 2124-4007 then you're both not using 90DNS and are console banned (rip).
- If you get 2137-7403 then you're both not using 90DNS and are CDN banned (double rip).

Additional error codes that you might get if you're successfully connected to 90DNS:
- 2124-8007 when trying to login/create new account
- 2807-1007 when trying to open a video on news
- 2807-1006 when trying to view the parental controls video
- 2160-8007 when trying to test connection
- 2801-1007 when opening "Social Network Posting Settings"
- 2137-8007 when trying to update system
- "Failed to load channel information" on "News Channel Settings" or "Find Channels"

---

## On Switch 2 "Ultranag"

(also incorrectly called supernag or nag, which refer to different things historically)

Switch and Switch 2 version update 21.x added a mechanism where Webkit (the browser, and most things using it like eshop, captive portal, etc) get locked out if a certain set of conditions is met. This shows a "This feature is not available." message when it occurs and you try to open something using Webkit.

tl;dr: 90dns doesn't cause ultranag (it happens by itself when you're offline), but 90dns (and other such solutions) cause it to apply to captive portal as well. A functional webkit entrypoint being wired up with a full exploit chain is considered unlikely (per Gezine), and you should use one of the other entrypoints we already have, like Civilization 7 cartridge, smilebasic4, any of the [artemis engine games](https://github.com/alula/switch-artemis-launcher) (like seedsow lullaby), etc. With those, ultranag causes no issues, and it is necessary to accept ultranag to inject the payload to your entrypoint game over the local network without letting your console check for updates. And if it really matters to you, we'll likely be able to get rid of ultranag with homebrew before long.

If you really want to hold off for a webkit exploit for some reason, or you're curious overall, then read on to the explanation below.

### Slightly more technical explanation

Thanks to capito27, Alula, salbla75 and Bilko for their work on understanding this. I've also done some looking into this myself.

Basically:
- There's 4 states for this: unknown, network_error, update_needed, no_update_needed.
- There's a 24 hour timer from when you've last successfully checked for a system update. (This uses the monotonic clock and the RTC, so you can't just mess with system time. The time checks use an HTTPS endpoint on Nintendo's end, so we cannot mess with NTP to tweak the RTC either.)
- In the "unknown" state or "no_update_needed" state, regardless of when the timer is at, captive portal works.
- In the "update_needed" or "network_error" state, captive portal does not work ("This feature is not available.").
- In all states except "unknown" or "no_update_needed" within the last 24 hours, all non-captive-portal-webkits (e.g. eshop) do not work ("This feature is not available.").
- "unknown" state is the default state before anything is known, such as a fresh console, possibly a factory reset, or after any system update. "network_error" is reached when there's any errors (DNS resolution, HTTPS validity, etc) when trying to check for updates when the console thinks it's online.
- Resetting RTC (e.g. through removing system battery) only puts the system back to "unknown" state if the last known state wasn't "update_needed" or "network_error". As such, this has no practical applicability, as unknown and no_update_needed behave almost identically.
- (This summary does not touch on the in-game, offline webkit.)

So, practically:
- If you take your console offline directly after it was successfully connected to update servers while being up to date, you still get "ultranag", but captive portal remains available. If you never ever connect a console to any network, this is also the case.
- If you ever fool the console into passing the connectivity check (which is one half of what 90dns does) but it cannot reach the nintendo servers to check for updates (which is the other half of what 90dns does), you get the "ultranag", and captive portal becomes unavailable. This is the case even if you do things like having an offline router that you only allow connection test to go through, there's no way around this, and if you want to have local network (needed for payload injection, ftp, etc) or non-nintendo internet (needed for homebrew, etc) connectivity you'll have the pay this price, and it's worth paying it so that you can send payloads to other entrypoints over the network.

But, as I said above, it doesn't matter in practice, as we have other entrypoints that we know work, as opposed to webkit, which is not believed to be likely to lead to a working exploit chain.

---

## Self-hosting Guide

**You don't have to self host.** You can simply use one of the IPs above and it'll have the same functionality. This is mostly for people who want to block more/less addresses or for people who have issues accessing dns servers outside of their networks due to their ISPs.

[The selfhosting guide was moved to SELFHOST.md](SELFHOST.md)

## Disclaimer

This is not guaranteed to prevent bans. It should, but I won't guarantee that.

Disabling 90dns (or going on a network without 90dns) after doing bannable things with 90dns WILL get you banned. If you enable 90dns, you shouldn't disable it. I recommend having a clean sysmmc and using 90dns all the time on your emummc, doing whatever you do. Taking a NAND backup before doing anything bannable, enabling 90dns, doing bannable things, then restoring said backup will also prevent a ban, but will use up a lot of time and shorten your NAND's life.
