package app.qinlin.door.shortcut

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import app.qinlin.door.data.DoorKey
import app.qinlin.door.data.QinlinApi
import app.qinlin.door.data.SecureStore
import java.util.concurrent.Executors

class OpenDoorActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val key = DoorKey(
      communityId = intent.getStringExtra(EXTRA_COMMUNITY_ID).orEmpty(),
      communityName = intent.getStringExtra(EXTRA_COMMUNITY_NAME).orEmpty(),
      doorControlId = intent.getStringExtra(EXTRA_DOOR_CONTROL_ID).orEmpty(),
      doorName = intent.getStringExtra(EXTRA_DOOR_NAME).orEmpty(),
    )
    if (key.communityId.isBlank() || key.doorControlId.isBlank()) {
      toast("钥匙信息不完整")
      finish()
      return
    }
    val executor = Executors.newSingleThreadExecutor()
    executor.execute {
      val result = runCatching {
        val configuration = SecureStore(this).load() ?: error("请先打开亲邻开门登录")
        QinlinApi(this).openDoor(configuration.sessionId, key)
      }
      Handler(Looper.getMainLooper()).post {
        if (result.isSuccess) {
          toast("${key.doorName}开门成功")
        } else {
          toast(result.exceptionOrNull()?.message ?: "开门失败")
        }
        executor.shutdown()
        finish()
      }
    }
  }

  private fun toast(message: String) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
  }

  companion object {
    const val EXTRA_COMMUNITY_ID = "communityId"
    const val EXTRA_COMMUNITY_NAME = "communityName"
    const val EXTRA_DOOR_CONTROL_ID = "doorControlId"
    const val EXTRA_DOOR_NAME = "doorName"
  }
}
