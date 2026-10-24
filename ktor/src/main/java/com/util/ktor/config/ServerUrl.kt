package com.util.ktor.config

import java.net.URI

/** 同步服务器地址、可选端口和公共路径的统一拼接规则。 */
object ServerUrl {
    fun baseUrl(address: String, port: String = "", pathPrefix: String = ""): String {
        var normalized = address.trim().replace('\\', '/')
        require(normalized.isNotEmpty()) { "服务器地址不能为空" }
        normalized = when {
            normalized.startsWith("https:", ignoreCase = true) ->
                "https://" + normalized.substringAfter(':').trimStart('/')
            normalized.startsWith("http:", ignoreCase = true) ->
                "http://" + normalized.substringAfter(':').trimStart('/')
            "://" !in normalized -> "http://$normalized"
            else -> normalized
        }
        val uri = try { URI(normalized) } catch (_: Exception) {
            throw IllegalArgumentException("服务器地址格式不正确")
        }
        require(uri.scheme in listOf("http", "https") && !uri.host.isNullOrBlank()) {
            "请输入有效的 HTTP 或 HTTPS 服务器地址"
        }
        require(uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null) {
            "服务器地址不能包含账号、查询参数或锚点"
        }
        val separatePort = port.trim()
        require(separatePort.isEmpty() ||
            (separatePort.all { it in '0'..'9' } && separatePort.toIntOrNull() in 1..65535)) {
            "端口范围为 1..65535，也可以留空"
        }
        require(uri.port == -1 || uri.port in 1..65535) { "服务器地址中的端口范围为 1..65535" }
        val effectivePort = separatePort.toIntOrNull() ?: uri.port.takeIf { it != -1 }
        val prefix = pathPrefix.trim().replace('\\', '/').trim('/')
        require(prefix.none { it in "?#:" }) { "公共前缀只能填写路径，例如 /stage-api" }
        val addressPath = uri.rawPath.orEmpty().trim('/')
        val combined = when {
            prefix.isEmpty() -> addressPath
            addressPath == prefix || addressPath.endsWith("/$prefix") -> addressPath
            addressPath.isEmpty() -> prefix
            else -> "$addressPath/$prefix"
        }
        val host = uri.host.let { if (':' in it && !it.startsWith('[')) "[$it]" else it }
        val origin = "${uri.scheme}://$host" + (effectivePort?.let { ":$it" } ?: "")
        return origin + if (combined.isEmpty()) "" else "/$combined"
    }

    /** 完整接口 URL 保持独立；相对接口路径保留公共前缀，并避免重复前缀。 */
    fun resolve(baseUrl: String, path: String): String {
        if (path.startsWith("http://", true) || path.startsWith("https://", true)) return path
        val base = URI(baseUrl)
        val prefix = base.rawPath.orEmpty().trim('/')
        val suffixIndex = path.indexOfAny(charArrayOf('?', '#')).let { if (it < 0) path.length else it }
        val relative = path.substring(0, suffixIndex).trimStart('/')
        val combined = when {
            prefix.isEmpty() || relative == prefix || relative.startsWith("$prefix/") -> relative
            relative.isEmpty() -> prefix
            else -> "$prefix/$relative"
        }
        return "${base.scheme}://${base.rawAuthority}/$combined${path.substring(suffixIndex)}"
    }
}
