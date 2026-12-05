package dev.huecoder.md3agent.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.settings.ApiFormat
import dev.huecoder.md3agent.ui.components.DropdownOption

@Composable
internal fun apiFormatOptions(formats: List<ApiFormat>, withSubscription: Boolean): List<DropdownOption<ApiFormat?>> {
    val options = formats.map { DropdownOption<ApiFormat?>(it, stringResource(it.label)) }
    if (!withSubscription) return options
    val subscription = DropdownOption<ApiFormat?>(null, stringResource(R.string.api_format_chatgpt_subscription))
    val insertAt = options.indexOfFirst { it.value == ApiFormat.OPENAI_RESPONSES } + 1
    return options.take(insertAt) + subscription + options.drop(insertAt)
}

private val ApiFormat.label: Int
    get() = when (this) {
        ApiFormat.OPENAI -> R.string.api_format_openai
        ApiFormat.OPENAI_RESPONSES -> R.string.api_format_openai_responses
        ApiFormat.ANTHROPIC -> R.string.api_format_anthropic
        ApiFormat.GEMINI -> R.string.api_format_gemini
        ApiFormat.ELEVENLABS -> R.string.api_format_elevenlabs
        ApiFormat.DEEPSEEK -> R.string.api_format_deepseek
    }
