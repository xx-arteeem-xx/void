package com.voidmsg.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.designsystem.component.VoidButton
import com.voidmsg.core.designsystem.component.VoidButtonVariant
import com.voidmsg.core.designsystem.component.VoidCard
import com.voidmsg.core.designsystem.component.VoidTopBar
import com.voidmsg.core.designsystem.theme.VoidColors
import com.voidmsg.core.designsystem.theme.VoidText
import com.voidmsg.core.designsystem.theme.VoidType
import com.voidmsg.core.domain.model.LockTimeout
import com.voidmsg.core.domain.usecase.GetDeviceIdentityUseCase
import com.voidmsg.core.domain.usecase.GetDonateInfoUseCase
import com.voidmsg.core.domain.usecase.GetLockTimeoutUseCase
import com.voidmsg.core.domain.usecase.LockAppUseCase
import com.voidmsg.core.domain.usecase.SetLockTimeoutUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

object SettingsRoutes {
    const val APP_SETTINGS = "app_settings"
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val getDeviceIdentity: GetDeviceIdentityUseCase,
    private val getDonateInfo: GetDonateInfoUseCase,
    private val getLockTimeout: GetLockTimeoutUseCase,
    private val setLockTimeout: SetLockTimeoutUseCase,
    private val lockApp: LockAppUseCase,
) : ViewModel() {

    data class State(
        val onion: String = "",
        val monero: String = "",
        val bitcoin: String = "",
        val lockTimeout: LockTimeout = LockTimeout.SEC_30,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val onion = (getDeviceIdentity() as? VoidResult.Ok)?.value?.onionAddress ?: ""
            val donate = getDonateInfo()
            _state.value = State(onion, donate.monero, donate.bitcoin, getLockTimeout())
        }
    }

    fun setTimeout(t: LockTimeout) {
        _state.value = _state.value.copy(lockTimeout = t)
        viewModelScope.launch { setLockTimeout(t) }
    }

    fun lockNow() = lockApp()
}

@Composable
fun AppSettingsScreen(onBack: () -> Unit, onLocked: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    Column(modifier = Modifier.fillMaxSize().background(VoidColors.BgPrimary)) {
        VoidTopBar(title = "> SETTINGS", onBack = onBack, modifier = Modifier.background(VoidColors.BgSecondary))
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionLabel("// identity")
            CopyRow("onion", state.onion)

            SectionLabel("// auto-lock")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LockTimeout.entries.forEach { t ->
                    val selected = t == state.lockTimeout
                    VoidText(
                        text = timeoutLabel(t),
                        style = VoidType.CaptionMono,
                        color = if (selected) VoidColors.Accent else VoidColors.TextSecondary,
                        modifier = Modifier
                            .clickable { vm.setTimeout(t) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                    )
                }
            }

            SectionLabel("// donate")
            CopyRow("monero", state.monero)
            CopyRow("bitcoin", state.bitcoin)

            Spacer(Modifier.height(12.dp))
            VoidButton("LOCK NOW", onClick = { vm.lockNow(); onLocked() }, variant = VoidButtonVariant.Secondary)
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    VoidText(text, style = VoidType.MicroMono, color = VoidColors.TextDisabled)
}

@Composable
private fun CopyRow(label: String, value: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    VoidCard {
        VoidText(label, style = VoidType.MicroMono, color = VoidColors.TextDisabled)
        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            VoidText(value.ifEmpty { "—" }, style = VoidType.CaptionMono, color = VoidColors.TextSecondary, modifier = Modifier.weight(1f), maxLines = 2)
            VoidText(
                if (copied) "// copied!" else "COPY",
                style = VoidType.CaptionMono,
                color = VoidColors.Accent,
                modifier = Modifier.clickable {
                    clipboard.setText(AnnotatedString(value))
                    copied = true
                },
            )
        }
    }
}

private fun timeoutLabel(t: LockTimeout): String = when (t) {
    LockTimeout.IMMEDIATE -> "0s"
    LockTimeout.SEC_30 -> "30s"
    LockTimeout.MIN_1 -> "1m"
    LockTimeout.MIN_5 -> "5m"
    LockTimeout.MIN_15 -> "15m"
}

fun NavGraphBuilder.settingsDestination(onBack: () -> Unit, onLocked: () -> Unit) {
    composable(SettingsRoutes.APP_SETTINGS) { AppSettingsScreen(onBack = onBack, onLocked = onLocked) }
}
