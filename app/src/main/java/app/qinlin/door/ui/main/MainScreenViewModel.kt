package app.qinlin.door.ui.main

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.qinlin.door.data.DoorKey
import app.qinlin.door.data.QinlinApi
import app.qinlin.door.data.QinlinApiException
import app.qinlin.door.data.SavedConfiguration
import app.qinlin.door.data.SecureStore
import app.qinlin.door.data.SessionSync
import app.qinlin.door.data.SessionTransfer
import app.qinlin.door.shortcut.DoorShortcuts
import app.qinlin.door.widget.DoorWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MainScreenUiState(
  val phone: String = "",
  val securityCode: String = "",
  val loggedIn: Boolean = false,
  val busy: Boolean = false,
  val doors: List<DoorKey> = emptyList(),
  val openingDoorId: String? = null,
  val successfulDoorId: String? = null,
)

class MainScreenViewModel(application: Application) : AndroidViewModel(application) {
  private val api = QinlinApi(application)
  private val store = SecureStore(application)
  private var configuration: SavedConfiguration? = store.load()
  private val _uiState =
    MutableStateFlow(
      MainScreenUiState(
        phone = configuration?.phone.orEmpty(),
        loggedIn = configuration != null,
      )
    )
  val uiState: StateFlow<MainScreenUiState> = _uiState.asStateFlow()
  private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 2)
  val messages: SharedFlow<String> = _messages.asSharedFlow()

  init {
    if (store.loadSyncSettings() != null) syncNow() else if (configuration != null) refreshDoors()
  }

  fun syncSettings(): Pair<String, String>? = store.loadSyncSettings()

  fun syncUp(serverUrl: String, passphrase: String) {
    val current = configuration ?: run { showMessage("先登录再同步"); return }
    if (passphrase.length < 6) { showMessage("口令至少6位"); return }
    if (serverUrl.isBlank()) { showMessage("填同步服务地址"); return }
    launchRequest {
      val stamped =
        if (current.sessionUpdatedAt > 0) current
        else current.copy(sessionUpdatedAt = System.currentTimeMillis() / 1000)
      configuration = stamped
      store.save(stamped)
      SessionSync.upload(serverUrl, passphrase, SessionTransfer.export(stamped, passphrase))
      store.saveSyncSettings(serverUrl.trim(), passphrase)
      showMessage("登录态已同步上传")
    }
  }

  fun syncDown(serverUrl: String? = null, passphrase: String? = null, silent: Boolean = false) {
    val settings =
      if (serverUrl != null && passphrase != null) serverUrl to passphrase
      else store.loadSyncSettings()
    if (settings == null) {
      if (!silent) showMessage("先填同步服务地址和口令")
      return
    }
    if (settings.second.length < 6) { showMessage("口令至少6位"); return }
    launchRequest {
      val blob = SessionSync.download(SessionSync.DEFAULT_URL, settings.second)
      if (blob == null) {
        if (!silent) showMessage("同步服务上还没有登录态")
        return@launchRequest
      }
      val imported = SessionTransfer.import(blob, settings.second)
      if (imported.sessionId == configuration?.sessionId) {
        if (!silent) showMessage("已是最新登录态")
        return@launchRequest
      }
      configuration = imported
      store.save(imported)
      store.saveSyncSettings(settings.first.trim(), settings.second)
      _uiState.update { it.copy(loggedIn = true, phone = imported.phone) }
      loadDoors()
      showMessage("登录态已同步")
    }
  }

  /** 双向同步：比登录态时间戳，本地新上传、服务端新拉取，相同不动。 */
  fun syncNow() {
    val settings = store.loadSyncSettings() ?: return
    launchRequest {
      val blob = SessionSync.download(SessionSync.DEFAULT_URL, settings.second)
      val local = configuration
      if (blob == null) {
        if (local != null) {
          val stamped =
            if (local.sessionUpdatedAt > 0) local
            else local.copy(sessionUpdatedAt = System.currentTimeMillis() / 1000)
          configuration = stamped
          store.save(stamped)
          SessionSync.upload(SessionSync.DEFAULT_URL, settings.second, SessionTransfer.export(stamped, settings.second))
        }
        return@launchRequest
      }
      val remote = SessionTransfer.import(blob, settings.second)
      when {
        local == null || remote.sessionUpdatedAt > local.sessionUpdatedAt ||
          (remote.sessionUpdatedAt == local.sessionUpdatedAt && remote.sessionId != local.sessionId) -> {
          configuration = remote
          store.save(remote)
          _uiState.update { it.copy(loggedIn = true, phone = remote.phone) }
          loadDoors()
          showMessage("登录态已同步")
        }
        local.sessionUpdatedAt > remote.sessionUpdatedAt -> {
          SessionSync.upload(SessionSync.DEFAULT_URL, settings.second, SessionTransfer.export(local, settings.second))
          loadDoors()
        }
        else -> loadDoors()
      }
    }
  }

  fun setPhone(value: String) {
    _uiState.update { it.copy(phone = value.filter(Char::isDigit).take(11)) }
  }

  fun setSecurityCode(value: String) {
    _uiState.update { it.copy(securityCode = value.filter(Char::isDigit).take(8)) }
  }

  fun sendSecurityCode() {
    val phone = uiState.value.phone
    if (!phone.matches(Regex("1\\d{10}"))) {
      showMessage("请输入 11 位手机号")
      return
    }
    launchRequest {
      api.sendSecurityCode(phone)
      showMessage("验证码已发送")
    }
  }

  fun login() {
    val phone = uiState.value.phone
    val code = uiState.value.securityCode
    if (!phone.matches(Regex("1\\d{10}")) || code.isBlank()) {
      showMessage("请输入手机号和短信验证码")
      return
    }
    launchRequest {
      val session = api.login(phone, code)
      configuration =
        SavedConfiguration(
          sessionId = session.sessionId,
          userId = session.userId,
          phone = phone,
          selectedKey = null,
          sessionUpdatedAt = System.currentTimeMillis() / 1000,
        )
      store.save(requireNotNull(configuration))
      _uiState.update {
        it.copy(
          loggedIn = true,
          securityCode = "",
        )
      }
      loadDoors()
      showMessage("登录成功")
      store.loadSyncSettings()?.let { (_, pass) ->
        runCatching {
          SessionSync.upload(SessionSync.DEFAULT_URL, pass, SessionTransfer.export(requireNotNull(configuration), pass))
        }
      }
    }
  }

  fun refreshDoors() {
    if (configuration == null || uiState.value.busy) return
    launchRequest { loadDoors() }
  }

  fun openDoor(key: DoorKey) {
    val current = configuration ?: return
    if (uiState.value.busy) return
    viewModelScope.launch {
      _uiState.update {
        it.copy(busy = true, openingDoorId = key.stableId, successfulDoorId = null)
      }
      try {
        withContext(Dispatchers.IO) { api.openDoor(current.sessionId, key) }
        showMessage("开门成功")
        _uiState.update {
          it.copy(busy = false, openingDoorId = null, successfulDoorId = key.stableId)
        }
        delay(1_600)
        _uiState.update {
          if (it.successfulDoorId == key.stableId) it.copy(successfulDoorId = null) else it
        }
      } catch (error: Exception) {
        handleRequestError(error)
      } finally {
        _uiState.update {
          if (it.openingDoorId == key.stableId) {
            it.copy(busy = false, openingDoorId = null)
          } else {
            it
          }
        }
      }
    }
  }

  fun moveDoor(fromIndex: Int, toIndex: Int) {
    _uiState.update { state ->
      if (fromIndex !in state.doors.indices || toIndex !in state.doors.indices || fromIndex == toIndex) {
        state
      } else {
        val reordered = state.doors.toMutableList()
        reordered.add(toIndex, reordered.removeAt(fromIndex))
        state.copy(doors = reordered)
      }
    }
  }

  fun persistDoorOrder() {
    val doors = uiState.value.doors
    viewModelScope.launch(Dispatchers.IO) { store.saveDoorOrder(doors) }
  }

  fun exportSession(passphrase: String): String? {
    val current = configuration ?: return null
    if (passphrase.length < 6) { showMessage("口令至少6位"); return null }
    return SessionTransfer.export(current, passphrase)
  }

  fun importSession(text: String, passphrase: String) {
    if (passphrase.length < 6) { showMessage("口令至少6位"); return }
    val imported = runCatching { SessionTransfer.import(text, passphrase) }
      .getOrElse { showMessage(it.message ?: "导入失败"); return }
    configuration = imported
    store.save(imported)
    _uiState.update { it.copy(loggedIn = true, phone = imported.phone) }
    refreshDoors()
    showMessage("登录态导入成功")
  }

  fun logout() {
    configuration = null
    store.clear()
    _uiState.value = MainScreenUiState()
    DoorShortcuts.clear(getApplication())
    DoorWidgetProvider.updateAll(getApplication())
    showMessage("已退出")
  }

  private fun loadDoors() {
    val current = configuration ?: return
    val doors = store.orderDoors(api.loadDoorKeys(current.sessionId))
    _uiState.update {
      it.copy(
        loggedIn = true,
        doors = doors,
      )
    }
    if (doors.isEmpty()) showMessage("没有可用钥匙")
    DoorShortcuts.publish(getApplication(), doors)
    DoorWidgetProvider.updateAll(getApplication())
  }

  private fun launchRequest(block: suspend () -> Unit) {
    if (uiState.value.busy) return
    viewModelScope.launch {
      _uiState.update { it.copy(busy = true) }
      try {
        withContext(Dispatchers.IO) { block() }
      } catch (error: Exception) {
        handleRequestError(error)
      } finally {
        _uiState.update { it.copy(busy = false) }
      }
    }
  }

  private fun handleRequestError(error: Exception) {
    if (error is QinlinApiException && error.code == 401) {
      configuration = null
      store.clear()
      _uiState.update {
        it.copy(
          loggedIn = false,
          busy = false,
          doors = emptyList(),
          openingDoorId = null,
          successfulDoorId = null,
        )
      }
      DoorWidgetProvider.updateAll(getApplication())
    }
    showMessage(error.message?.takeIf(String::isNotBlank) ?: "请求失败")
  }

  private fun showMessage(message: String) {
    _messages.tryEmit(message)
  }
}
