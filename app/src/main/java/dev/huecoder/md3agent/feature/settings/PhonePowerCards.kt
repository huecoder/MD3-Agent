package dev.huecoder.md3agent.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Key
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.PhonePower
import dev.huecoder.md3agent.data.settings.PhoneUseSettings
import dev.huecoder.md3agent.system.server.PhoneServerLink
import dev.huecoder.md3agent.system.shell.ShizukuShell
import kotlinx.coroutines.CancellationException

internal sealed interface PowerCheck {
    data object Running : PowerCheck
    data object Ready : PowerCheck
    data class Failed(val reason: String) : PowerCheck
}

internal class PowerProbe(private val link: PhoneServerLink, private val shizuku: ShizukuShell) {
    suspend fun check(power: PhonePower): PowerCheck? {
        if (power == PhonePower.OFF) return null
        if (power == PhonePower.SHIZUKU) shizuku.requestPermission()
        return try {
            link.check(power)
            PowerCheck.Ready
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PowerCheck.Failed(e.message ?: e.javaClass.simpleName)
        }
    }
}

@Composable
internal fun PhonePowerCards(
    current: PhoneUseSettings,
    check: PowerCheck?,
    onPower: (PhonePower) -> Unit,
    modifier: Modifier = Modifier,
) {
    CardGroup(modifier) {
        card { shape ->
            FormCard(
                icon = MaterialSymbols.Rounded.Key,
                title = stringResource(R.string.phone_power),
                summary = when (check) {
                    null -> stringResource(R.string.phone_power_hint)
                    PowerCheck.Running -> stringResource(R.string.phone_power_connecting)
                    PowerCheck.Ready -> stringResource(R.string.phone_power_ready)
                    is PowerCheck.Failed -> check.reason
                },
                shape = shape,
            ) {
                SegmentedChoices(POWER_CHOICES, current.power, onSelect = onPower)
            }
        }
    }
}

private val POWER_CHOICES = listOf(
    Choice(PhonePower.OFF, R.string.phone_power_off),
    Choice(PhonePower.SHIZUKU, R.string.access_mode_shizuku),
    Choice(PhonePower.ROOT, R.string.access_mode_root),
)
