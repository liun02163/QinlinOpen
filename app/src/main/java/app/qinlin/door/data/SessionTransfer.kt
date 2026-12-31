package app.qinlin.door.data

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/** 登录态导出/导入：用用户自设口令 AES-GCM 加密，文本可复制到另一台手机导入。 */
object SessionTransfer {
  private const val PREFIX = "QINLIN-SESSION-v1:"

  fun export(configuration: SavedConfiguration, passphrase: String): String {
    val plain = JSONObject()
      .put("sessionId", configuration.sessionId)
      .put("userId", configuration.userId.orEmpty())
      .put("phone", configuration.phone)
      .put("sessionUpdatedAt", configuration.sessionUpdatedAt)
      .toString().toByteArray(Charsets.UTF_8)
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, deriveKey(passphrase, salt), GCMParameterSpec(128, iv))
    val payload = salt + iv + cipher.doFinal(plain)
    return PREFIX + Base64.encodeToString(payload, Base64.NO_WRAP)
  }

  fun import(text: String, passphrase: String): SavedConfiguration {
    val trimmed = text.trim()
    require(trimmed.startsWith(PREFIX)) { "不是登录态导出文本" }
    val payload = Base64.decode(trimmed.removePrefix(PREFIX), Base64.NO_WRAP)
    require(payload.size > 28) { "导出文本不完整" }
    val salt = payload.copyOfRange(0, 16)
    val iv = payload.copyOfRange(16, 28)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, deriveKey(passphrase, salt), GCMParameterSpec(128, iv))
    val plain = try {
      cipher.doFinal(payload.copyOfRange(28, payload.size))
    } catch (e: Exception) {
      throw IllegalArgumentException("口令不对或文本已损坏")
    }
    val root = JSONObject(String(plain, Charsets.UTF_8))
    return SavedConfiguration(
      sessionId = root.getString("sessionId"),
      userId = root.optString("userId").takeIf(String::isNotBlank),
      phone = root.optString("phone"),
      selectedKey = null,
      sessionUpdatedAt = root.optLong("sessionUpdatedAt", 0),
    )
  }

  private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
    val spec = PBEKeySpec(passphrase.toCharArray(), salt, 120_000, 256)
    val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    return SecretKeySpec(key, "AES")
  }
}
