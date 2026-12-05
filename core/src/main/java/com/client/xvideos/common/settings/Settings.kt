package com.client.xvideos.common.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.client.xvideos.common.settings.element.NAccessSettings
import com.client.xvideos.common.settings.element.SettingElementBoolean
import com.client.xvideos.common.settings.element.SettingElementInt
import com.client.xvideos.common.settings.element.SettingElementSecureCredentials
import com.client.xvideos.common.settings.element.SettingElementString
import com.client.xvideos.common.applock.AppLockTimeout
import com.client.xvideos.common.net.doh.DohProvider
import com.client.xvideos.common.translation.TranslationEngine
import timber.log.Timber

//data class DC_galleryCount(var g0: Boolean, var g1: Boolean, var g2: Boolean, var g3: Boolean, var g4: Boolean )

/**
 * Централизованная точка доступа к настройкам приложения, которые хранятся в [SharedPreferences].
 *
 * Объект инициализируется один раз через [init], после чего предоставляет ленивый доступ
 * к типизированным настройкам через обёртки [SettingElementBoolean], [SettingElementInt]
 * и [SettingElementString].
 *
 * Настройки сгруппированы по функциональным зонам приложения:
 * - `r_*` — настройки разделов R;
 * - `l_*` — настройки разделов L;
 * - `x_*` — настройки раздела X.
 *
 * Важно: [init] должен быть вызван до первого обращения к любому полю объекта,
 * иначе доступ к `pref` приведёт к ошибке инициализации.
 */
object Settings {

    private lateinit var pref: SharedPreferences

    /** `true`, если [init] уже вызван с экземпляром SharedPreferences. */
    val isInitialized: Boolean get() = ::pref.isInitialized

    /**
     * Зашифрованное хранилище для секретов. `null`, если Keystore недоступен
     * (Compose Preview) или [init] вызвали без контекста.
     */
    private var securePref: Lazy<SharedPreferences?> = lazyOf(null)

    /**
     * @param prefs общий файл настроек.
     * @param context нужен, чтобы открыть зашифрованное хранилище для учётных
     *   данных. Без него секреты не сохраняются на диск — см.
     *   [SettingElementSecureCredentials].
     */
    fun init(prefs: SharedPreferences, context: Context? = null) {
        pref = prefs
        val appContext = context?.applicationContext
        securePref = lazy {
            appContext?.let(SecureCredentialStore::createOrNull)?.also { secure ->
                migrateLusciousCredentials(prefs, secure)
            }
        }
    }

    /** Убирает старые открытые данные и у тех, кто больше не открывает раздел L. */
    fun migrateLegacyCredentialsIfPresent() {
        if (isInitialized && (pref.contains(KEY_L_LOGIN) || pref.contains(KEY_L_PASS))) {
            securePref.value
        }
    }

    fun readRedgifsSession(): String? = securePref.value?.getString(KEY_R_SESSION, null)

    // Проверяем Boolean результат commit(), KTX edit(commit = true) возвращает Unit.
    @SuppressLint("UseKtx")
    fun writeRedgifsSession(value: String?): Boolean = securePref.value
        ?.edit()
        ?.putString(KEY_R_SESSION, value)
        ?.commit() == true

    // Проверяем Boolean результат commit(), KTX edit(commit = true) возвращает Unit.
    @SuppressLint("UseKtx")
    private fun migrateLusciousCredentials(prefs: SharedPreferences, secure: SharedPreferences) {
        val legacyLogin = prefs.getString(KEY_L_LOGIN, null)
        val legacyPass = prefs.getString(KEY_L_PASS, null)
        if (legacyLogin == null && legacyPass == null) return

        if (!legacyLogin.isNullOrEmpty() || !legacyPass.isNullOrEmpty()) {
            val saved = secure.edit()
                .putString(KEY_L_LOGIN, legacyLogin?.takeIf { it.isNotEmpty() } ?: secure.getString(KEY_L_LOGIN, ""))
                .putString(KEY_L_PASS, legacyPass?.takeIf { it.isNotEmpty() } ?: secure.getString(KEY_L_PASS, ""))
                .commit()
            if (!saved) {
                Timber.w("Settings: не удалось записать учётные данные L в зашифрованное хранилище")
                return
            }
        }

        prefs.edit(commit = true) {
            remove(KEY_L_LOGIN)
            remove(KEY_L_PASS)
        }
        Timber.i("Settings: учётные данные L перенесены в зашифрованное хранилище")
    }

    private const val KEY_L_LOGIN = "l_login"
    private const val KEY_L_PASS = "l_pass"
    private const val KEY_R_SESSION = "r_account_session"

    //-- app ---

    val translation_engine by lazy {
        SettingElementString(pref, "translation_engine", TranslationEngine.NONE.name)
    }

    val image_cache_ram_percent by lazy { SettingElementInt(pref, "image_cache_ram_percent", 10) }

    val image_cache_disk_enabled by lazy { SettingElementBoolean(pref, "image_cache_disk_enabled", true) }

    val image_cache_disk_size_mb by lazy { SettingElementInt(pref, "image_cache_disk_size_mb", 500) }

    val app_lock_enabled by lazy { SettingElementBoolean(pref, "app_lock_enabled", false) }

    /**
     * Время нахождения в фоне (в секундах) до автоматической блокировки приложения.
     * Значения: 0 — сразу, 30, 60, 300, -1 — никогда. По умолчанию 60 сек (1 минута).
     */
    val app_lock_timeout_seconds by lazy {
        SettingElementInt(pref, "app_lock_timeout_seconds", AppLockTimeout.DEFAULT.seconds)
    }

    /**
     * Инкогнито для клавиатуры: отключает персонализированное обучение IME,
     * автозамену и историю в словаре клавиатуры для конфиденциального ввода.
     */
    val keyboard_incognito_enabled by lazy { SettingElementBoolean(pref, "keyboard_incognito_enabled", true) }

    /**
     * Маскировка приложения: смена иконки и имени на «Калькулятор» со скрытым
     * экраном расчётов для ввода PIN-кода.
     */
    val camouflage_calculator_enabled by lazy { SettingElementBoolean(pref, "camouflage_calculator_enabled", false) }

    /**
     * Размытие экрана приложения в карусели недавних задач (Recent Apps / диспетчере задач)
     * для защиты приватности от подглядывания.
     */
    val blur_recent_tasks by lazy { SettingElementBoolean(pref, "blur_recent_tasks", true) }

    /**
     * Стиль отображения плавающих кнопок быстрой прокрутки (FLAT, BLUR, GLASS).
     */
    val scroll_buttons_effect by lazy {
        SettingElementString(pref, "scroll_buttons_effect", ScrollButtonEffect.BLUR.name)
    }

    val video_frame_interpolation by lazy { SettingElementBoolean(pref, "video_frame_interpolation", true) }
    val video_frame_interpolation_max_fps by lazy { SettingElementInt(pref, "video_frame_interpolation_max_fps", 120) }
    val open_svpflow_options by lazy { SettingElementString(pref, "open_svpflow_options") }
    val player_frame_drop_monitor by lazy { SettingElementBoolean(pref, "player_frame_drop_monitor", true) }

    /**
     * Включение/выключение DNS-over-HTTPS (DoH).
     */
    val doh_enabled by lazy { SettingElementBoolean(pref, "doh_enabled", true) }

    /**
     * Выбранный провайдер DoH (CLOUDFLARE, GOOGLE, ADGUARD, CUSTOM).
     */
    val doh_provider by lazy { SettingElementString(pref, "doh_provider", DohProvider.CLOUDFLARE.name) }

    /**
     * Пользовательский URL DoH-резолвера (при doh_provider = CUSTOM).
     */
    val doh_custom_url by lazy { SettingElementString(pref, "doh_custom_url", "") }

    /**
     * Автоматический fallback на системный DNS при недоступности DoH.
     */
    val doh_fallback_to_system by lazy { SettingElementBoolean(pref, "doh_fallback_to_system", true) }

    /**
     * Запрашивать только IPv4-адреса (отключает AAAA-запросы для ускорения резолвинга).
     */
    val doh_ipv4_only by lazy { SettingElementBoolean(pref, "doh_ipv4_only", true) }

    val p2p_background_receive by lazy { SettingElementBoolean(pref, "p2p_background_receive", false) }


    //-- red ---




    /**
     * Текущее количество столбиков в R Gifs Tab: 2, 3 или 4.
     */
    val r_explorerGifsTab_column_current_count by lazy { SettingElementInt(pref, "r_explorerGifsTab_column_current_count", 2) }





    /**
     * Текущее количество столбиков в R Saved Likes Tab: 2, 3 или 4.
     */
    val r_likesTab_column_current_count by lazy { SettingElementInt(pref, "r_likesTab_column_current_count", 2) }
    val r_download_view by lazy { SettingElementString(pref, "r_download_view", "DETAILS") }
    val r_download_sort by lazy { SettingElementString(pref, "r_download_sort", "DATE") }






    /**
     * Текущее количество столбиков в R Saved Collection Tab: 2, 3 или 4.
     */
    val r_collectionTab_column_current_count by lazy { SettingElementInt( pref, "r_collectionTab_column_current_count", 2 ) }

    val r_current_count_niches by lazy { SettingElementInt(pref, "current_count_niches", 2) }
    val r_niche_infinite_scroll by lazy { SettingElementBoolean(pref, "r_niche_infinite_scroll", true) }
    val r_profile_infinite_scroll by lazy { SettingElementBoolean(pref, "r_profile_infinite_scroll", true) }


    //-- L ---

    // Логин и пароль. Лежат в зашифрованном хранилище, а не в общем файле
    // настроек: раньше пароль от стороннего сервиса хранился открытым текстом
    // рядом с остальными настройками. Старые значения переносятся при открытии хранилища.
    val l_profile by lazy { SettingElementSecureCredentials(securePref.value, KEY_L_LOGIN, KEY_L_PASS) }

    /**
     * Размер миниатюры в галерее
     */
    val thumbalistSize by lazy { SettingElementString( pref, "thumbalistSize", ThumbnailsSize.SMALL.value ) }

    val l_fullscreen_vertical_pager by lazy { SettingElementBoolean(pref, "l_fullscreen_vertical_pager", false) }
    val l_waifu2x_limit_enabled by lazy { SettingElementBoolean(pref, "l_waifu2x_limit_enabled", false) }
    val l_waifu2x_limit_megapixels by lazy { SettingElementInt(pref, "l_waifu2x_limit_megapixels", 10) }
    val l_waifu2x_noise_level by lazy { SettingElementInt(pref, "l_waifu2x_noise_level", 1) }
    val l_picture_enhancement by lazy { SettingElementString(pref, "l_picture_enhancement", "") }
    val l_picture_enhancement_show_details by lazy {
        SettingElementBoolean(pref, "l_picture_enhancement_show_details", false)
    }

    /**
     * Текущее количество столбиков в L Gifs Tab
     */
    val l_gifsTab_column_current_count by lazy { pref.columnCountSetting("l_gifsTab_column_current_count") }

    /**
     * Текущее количество столбиков в L Likes Tab
     */
    val l_likesTab_column_current_count by lazy { pref.columnCountSetting("l_likesTab_column_current_count") }

    /**
     * Текущее количество столбиков в L Collection Tab
     */
    val l_collectionTab_column_current_count by lazy { pref.columnCountSetting("l_collectionTab_column_current_count") }

    //Порядок сохранённых альбомов L: номер в LSavedAlbumsOrder (0 — сначала новые)
    val l_savedAlbums_order by lazy { SettingElementInt(pref, "l_savedAlbums_order", 0) }

    //-- N (nHentai) ---
    val n_fullscreen_vertical_pager by lazy { SettingElementBoolean(pref, "n_fullscreen_vertical_pager", false) }
    val n_galleriesTab_column_current_count by lazy { pref.columnCountSetting("n_galleriesTab_column_current_count") }
    val n_saved_column_current_count by lazy { pref.columnCountSetting("n_saved_column_current_count") }
    val n_likesTab_column_current_count by lazy { pref.columnCountSetting("n_likesTab_column_current_count") }
    val n_collectionTab_column_current_count by lazy { pref.columnCountSetting("n_collectionTab_column_current_count") }






    //-- X ---

    // Логин и пароль X — в том же зашифрованном хранилище, что и профиль L.
    // Сохраняются только после удачного входа: по ним раздел X входит заново,
    // когда сессия на сайте закончилась.
    val x_profile by lazy { SettingElementSecureCredentials(securePref.value, "x_login", "x_pass") }

    //Категория X (лента, поиск, теги, рейтинг канала): имя XCategory из feature-x
    val x_category by lazy { SettingElementString(pref, "x_category", "STRAIGHT") }

    //Порядок списков подписок в Saved: номер в XSubscriptionsOrder (0 — сначала новые)
    val x_subscriptions_channels_order by lazy { SettingElementInt(pref, "x_subscriptions_channels_order", 0) }
    val x_subscriptions_models_order by lazy { SettingElementInt(pref, "x_subscriptions_models_order", 0) }

    // Профиль N (логин и пароль в зашифрованном хранилище, кука сессии и API-ключ для повышенных лимитов API)
    val n_profile by lazy { SettingElementSecureCredentials(securePref.value, "n_login", "n_pass") }
    val nAccess by lazy { NAccessSettings(pref, securePref.value) }

}
