package app.oryvexdt.desktop

object SystemProxy {
    private val osName = System.getProperty("os.name").lowercase()

    fun enable(httpHost: String, httpPort: Int) {
        runCatching {
            when {
                osName.contains("win") -> {
                    val key = """HKCU\Software\Microsoft\Windows\CurrentVersion\Internet Settings"""
                    exec("reg", "add", key, "/v", "ProxyEnable", "/t", "REG_DWORD", "/d", "1", "/f")
                    exec("reg", "add", key, "/v", "ProxyServer", "/t", "REG_SZ", "/d", "$httpHost:$httpPort", "/f")
                }
                osName.contains("linux") -> {
                    exec("gsettings", "set", "org.gnome.system.proxy", "mode", "manual")
                    exec("gsettings", "set", "org.gnome.system.proxy.http", "host", httpHost)
                    exec("gsettings", "set", "org.gnome.system.proxy.http", "port", httpPort.toString())
                    exec("gsettings", "set", "org.gnome.system.proxy.https", "host", httpHost)
                    exec("gsettings", "set", "org.gnome.system.proxy.https", "port", httpPort.toString())
                }
                osName.contains("mac") -> {
                    exec("networksetup", "-setwebproxy", "Wi-Fi", httpHost, httpPort.toString())
                    exec("networksetup", "-setsecurewebproxy", "Wi-Fi", httpHost, httpPort.toString())
                }
            }
        }
    }

    fun disable() {
        runCatching {
            when {
                osName.contains("win") -> {
                    val key = """HKCU\Software\Microsoft\Windows\CurrentVersion\Internet Settings"""
                    exec("reg", "add", key, "/v", "ProxyEnable", "/t", "REG_DWORD", "/d", "0", "/f")
                }
                osName.contains("linux") -> {
                    exec("gsettings", "set", "org.gnome.system.proxy", "mode", "none")
                }
                osName.contains("mac") -> {
                    exec("networksetup", "-setwebproxystate", "Wi-Fi", "off")
                    exec("networksetup", "-setsecurewebproxystate", "Wi-Fi", "off")
                }
            }
        }
    }

    private fun exec(vararg cmd: String) {
        ProcessBuilder(*cmd).redirectErrorStream(true).start().waitFor()
    }
}
