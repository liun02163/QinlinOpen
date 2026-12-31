package app.qinlin.door.data

import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import org.json.JSONObject

/** 登录态同步：服务端只存口令加密文本，鉴权令牌由口令派生。 */
object SessionSync {
  // 同步服务地址写死（陛下 2026-12-31 定，不用填）
  const val DEFAULT_URL = "https://airtype.lz27.ggff.net:9443/qinlin"

  fun token(passphrase: String): String =
    MessageDigest.getInstance("SHA-256")
      .digest("$passphrase:qinlin-sync-v1".toByteArray(StandardCharsets.UTF_8))
      .joinToString("") { "%02x".format(it) }

  fun upload(serverUrl: String, passphrase: String, blob: String) {
    val conn = open(serverUrl, passphrase, "PUT")
    conn.doOutput = true
    conn.outputStream.use {
      it.write(JSONObject().put("blob", blob).toString().toByteArray(StandardCharsets.UTF_8))
    }
    check(conn.responseCode in 200..299) { "同步上传失败（HTTP ${conn.responseCode}）" }
    conn.disconnect()
  }

  fun download(serverUrl: String, passphrase: String): String? {
    val conn = open(serverUrl, passphrase, "GET")
    val code = conn.responseCode
    val text =
      (if (code >= 400) conn.errorStream else conn.inputStream)
        ?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
    conn.disconnect()
    check(code in 200..299) { "同步拉取失败（HTTP $code）" }
    val blob = JSONObject(text).optString("blob")
    return blob.takeIf { it.isNotBlank() && it != "null" }
  }

  private fun open(serverUrl: String, passphrase: String, method: String): HttpURLConnection {
    val base = serverUrl.trim().trimEnd('/')
    val conn = URI("$base/session").toURL().openConnection() as HttpURLConnection
    conn.requestMethod = method
    conn.connectTimeout = 15_000
    conn.readTimeout = 15_000
    conn.setRequestProperty("Authorization", "Bearer ${token(passphrase)}")
    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
    return conn
  }
}
