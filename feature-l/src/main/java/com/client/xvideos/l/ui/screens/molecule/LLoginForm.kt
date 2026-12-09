package com.client.xvideos.l.ui.screens.molecule

import com.client.xvideos.common.theme.Theme

import android.os.Build
import android.view.autofill.AutofillManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.client.xvideos.common.applock.atom.SecurePasswordToolbar
import com.client.xvideos.common.settings.Settings
import com.client.xvideos.common.snackbar.SnackBar
import com.client.xvideos.common.ui.AllowWindowAutofill
import com.client.xvideos.common.ui.HintTooltip
import com.client.xvideos.common.ui.IncognitoKeyboard
import com.client.xvideos.common.ui.adaptive.adaptiveContentWidth
import com.client.xvideos.common.ui.adaptive.capOutsideCompactDp
import com.client.xvideos.common.ui.adaptive.currentWidthClass
import com.client.xvideos.common.util.getTopInsetDp
import timber.log.Timber

private const val URL_LUSCIOUS = "https://www.luscious.net"
private val TEXT_COLOR_MUTED = Color(0xFFB8B7B7)
private val FIELD_TEXT_STYLE = TextStyle(fontSize = 24.sp)
private const val LOGIN_FORM_MAX_WIDTH_DP = 420


/**
 * Форма входа в профиль L: логин, пароль, «Сохранить», «Назад».
 *
 * Показывается в двух местах: раздел L рисует её, пока профиль не задан, а
 * настройки — вместо своей страницы L, по кнопке «Войти».
 *
 * Набранные логин и пароль форма не хранит: их держит экран
 * (`LLoginFormState` в его ScreenModel), иначе они терялись бы при
 * пересоздании активности или уходили в её сохранённое состояние.
 *
 * @param onSkip «Пропустить» — работать без авторизации. `null` прячет кнопку:
 * в настройках пользователь пришёл именно входить.
 * @param modifier применяется к корню формы, до её фона и отступов.
 */
@Suppress("LongMethod")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LLoginForm(
    login: String,
    password: String,
    onLoginChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSaved: () -> Unit,
    onBack: () -> Unit,
    onSkip: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    // Форма рассчитана на менеджер паролей: поля ниже объявлены как логин и
    // пароль, а сохранение завершает сеанс автозаполнения. Окно приложения от
    // автозаполнения закрыто, здесь запрет снимается на время показа формы.
    AllowWindowAutofill()

    var passwordVisible by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val autofillManager = remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.getSystemService(AutofillManager::class.java)
        else null
    }
    val uriHandler = LocalUriHandler.current

    val onTogglePasswordVisible = remember { { passwordVisible = !passwordVisible } }

    val onSaveCredentials = remember(login, password, autofillManager, onSaved) {
        {
            val normalizedLogin = login.trim()
            if (normalizedLogin.isBlank() || password.isBlank()) {
                SnackBar.warning("Введите логин и пароль L")
            } else {
                Settings.l_profile.save(normalizedLogin, password)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) autofillManager?.commit()
                SnackBar.success("Данные для входа в L сохранены")
                onSaved()
            }
        }
    }

    val onOpenWebsite: () -> Unit = remember(uriHandler) {
        {
            runCatching {
                uriHandler.openUri(URL_LUSCIOUS)
            }.onFailure { e ->
                Timber.w("LLoginForm: не удалось открыть ссылку L: ${e.javaClass.simpleName}")
                SnackBar.error("Не удалось открыть ссылку")
            }.let {}
        }
    }

    val keyboardActions = remember(onSaveCredentials) {
        KeyboardActions(onDone = { onSaveCredentials() })
    }

    val textFieldColors = TextFieldDefaults.colors(
        focusedContainerColor = Color(0xFF484848),
        unfocusedContainerColor = Color(0xFF3A3A3A),
        focusedTextColor = TEXT_COLOR_MUTED,
        unfocusedTextColor = TEXT_COLOR_MUTED,
        focusedIndicatorColor = Color(0xFF888888),
    )

    val passwordTrailingIcon: @Composable () -> Unit = remember(passwordVisible) {
        {
            val hint = if (passwordVisible) "Скрыть пароль" else "Показать пароль"
            HintTooltip(text = hint) {
                IconButton(onClick = onTogglePasswordVisible) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = hint,
                        tint = TEXT_COLOR_MUTED
                    )
                }
            }
        }
    }

    val scrollState = rememberScrollState()
    // Форма занимает весь экран, а статус-бар и вырез камеры лежат поверх неё.
    // Пока клавиатура закрыта, содержимое стоит по центру и до них не достаёт;
    // с открытой клавиатурой оно начинается от верхнего края, и первая строка
    // оказывалась под значками статус-бара.
    val topInset = getTopInsetDp()

    // На широком окне форма не шире 420dp по центру, как форма замка; фон и
    // прокрутка — на всю ширину. На телефоне null: разметка прежняя.
    val formCap = capOutsideCompactDp(currentWidthClass(), LOGIN_FORM_MAX_WIDTH_DP)

    Column(
        modifier = modifier
            .background(Color(0xFF212121))
            .fillMaxSize()
            .imePadding()
            .verticalScroll(scrollState)
            .then(formCap?.let { Modifier.adaptiveContentWidth(it.dp) } ?: Modifier)
            .padding(top = topInset)
            .padding(horizontal = 16.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {

        Text(
            text = URL_LUSCIOUS,
            fontStyle = FontStyle.Italic,
            textDecoration = TextDecoration.Underline,
            color = Theme.L.b0,
            modifier = Modifier.clickable(onClick = onOpenWebsite),
            fontSize = 24.sp
        )

        Spacer(modifier = Modifier.height(32.dp))

        Text(
            text = "Авторизация",
            style = MaterialTheme.typography.headlineMedium,
            color = Theme.L.textColor
        )

        Spacer(modifier = Modifier.height(32.dp))

        Text(
            "Логин",
            color = Theme.L.textColor,
            fontSize = 22.sp,
            fontFamily = Theme.L.fontFamilyKarla
        )

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = login,
            onValueChange = onLoginChange,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentType = ContentType.Username },
            singleLine = true,
            keyboardOptions = IncognitoKeyboard.options(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next
            ),
            colors = textFieldColors,
            textStyle = FIELD_TEXT_STYLE
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            "Пароль",
            color = Theme.L.textColor,
            fontSize = 22.sp,
            fontFamily = Theme.L.fontFamilyKarla
        )

        Spacer(modifier = Modifier.height(8.dp))

        SecurePasswordToolbar {
            OutlinedTextField(
                value = password,
                onValueChange = onPasswordChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentType = ContentType.Password },
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = passwordTrailingIcon,
                keyboardOptions = IncognitoKeyboard.options(
                    forceIncognito = true,
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = keyboardActions,
                singleLine = true,
                colors = textFieldColors,
                textStyle = FIELD_TEXT_STYLE
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        HorizontalDivider(color = Color.DarkGray)

        Spacer(modifier = Modifier.height(32.dp))

        val buttonShape = RoundedCornerShape(8.dp)

        Button(
            onClick = onSaveCredentials,
            modifier = Modifier.fillMaxWidth().height(64.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Theme.L.primaryColor),
            shape = buttonShape
        ) {
            Text(
                "Сохранить",
                fontSize = 22.sp,
                fontFamily = Theme.L.fontFamilyKarla
            )
        }
        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth().height(64.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Theme.L.b0),
            shape = buttonShape
        ) {
            Text(
                "Назад",
                fontSize = 22.sp,
                fontFamily = Theme.L.fontFamilyKarla
            )
        }

        if (onSkip != null) {
            TextButton(
                onClick = onSkip,
                modifier = Modifier.padding(top = 24.dp).fillMaxWidth().height(64.dp),
                shape = buttonShape
            ) {
                Text(
                    text = "Пропустить",
                    fontSize = 22.sp,
                    fontFamily = Theme.L.fontFamilyKarla,
                    color = Theme.L.b0,
                )
            }
        }
    }
}

@Preview(showBackground = false)
@Composable
private fun LLoginFormPreview() {
    LLoginForm(
        login = "preview_user",
        password = "",
        onLoginChange = {},
        onPasswordChange = {},
        onSaved = {},
        onBack = {},
        onSkip = {}
    )
}

@Preview(showBackground = false)
@Composable
private fun LLoginFormWithoutSkipPreview() {
    LLoginForm(
        login = "",
        password = "",
        onLoginChange = {},
        onPasswordChange = {},
        onSaved = {},
        onBack = {},
        onSkip = null
    )
}
