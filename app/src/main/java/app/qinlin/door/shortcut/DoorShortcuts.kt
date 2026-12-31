package app.qinlin.door.shortcut

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import app.qinlin.door.R
import app.qinlin.door.data.DoorKey

object DoorShortcuts {
  fun publish(context: Context, doors: List<DoorKey>) {
    val manager = context.getSystemService(ShortcutManager::class.java) ?: return
    val max = manager.maxShortcutCountPerActivity.coerceAtLeast(1)
    val shortcuts = doors.take(max).map { key ->
      val intent = Intent(context, OpenDoorActivity::class.java)
        .setAction(Intent.ACTION_VIEW)
        .putExtra(OpenDoorActivity.EXTRA_COMMUNITY_ID, key.communityId)
        .putExtra(OpenDoorActivity.EXTRA_COMMUNITY_NAME, key.communityName)
        .putExtra(OpenDoorActivity.EXTRA_DOOR_CONTROL_ID, key.doorControlId)
        .putExtra(OpenDoorActivity.EXTRA_DOOR_NAME, key.doorName)
      ShortcutInfo.Builder(context, "door_${key.stableId}")
        .setShortLabel("开${key.doorName}")
        .setLongLabel("开${key.displayName}")
        .setIcon(Icon.createWithResource(context, R.drawable.ic_lock_open))
        .setIntent(intent)
        .build()
    }
    runCatching { manager.dynamicShortcuts = shortcuts }
  }

  fun clear(context: Context) {
    val manager = context.getSystemService(ShortcutManager::class.java) ?: return
    runCatching { manager.removeAllDynamicShortcuts() }
  }
}
