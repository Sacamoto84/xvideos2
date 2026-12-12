package com.client.xvideos.calculator

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.client.xvideos.R
import timber.log.Timber

/**
 * Управляет переключением значка и имени приложения на рабочем столе Android.
 *
 * Переключает видимость между стандартной [com.client.xvideos.SplashActivity]
 * и псевдонимом `CalculatorAlias`.
 */
object LauncherAliasManager {

    private const val SPLASH_ACTIVITY = "com.client.xvideos.SplashActivity"
    private const val CALCULATOR_ALIAS = "com.client.xvideos.CalculatorAlias"

    fun setCalculatorAliasEnabled(context: Context, enabled: Boolean) {
        val packageManager = context.packageManager
        val splashComponent = ComponentName(context, SPLASH_ACTIVITY)
        val calculatorComponent = ComponentName(context, CALCULATOR_ALIAS)

        try {
            val currentCalculatorState = packageManager.getComponentEnabledSetting(calculatorComponent)
            val isAlreadyEnabled = currentCalculatorState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            if (enabled == isAlreadyEnabled) return

            if (enabled) {
                // Сначала включаем псевдоним калькулятора, затем отключаем основной сплэш
                packageManager.setComponentEnabledSetting(
                    calculatorComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
                packageManager.setComponentEnabledSetting(
                    splashComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            } else {
                // Сначала включаем основной сплэш, затем отключаем псевдоним калькулятора
                packageManager.setComponentEnabledSetting(
                    splashComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
                packageManager.setComponentEnabledSetting(
                    calculatorComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        } catch (e: Exception) {
            Timber.e(e, "Не удалось переключить состояние launcher alias")
        }
    }

    /**
     * Динамически обновляет заголовок и значок задачи в списке недавних приложений (Overview / Recents).
     *
     * При включенном камуфляже заменяет системное имя и иконку на «Калькулятор»,
     * чтобы приложение не демаскировало себя в диспетчере задач Android.
     */
    fun updateTaskDescription(activity: Activity, isCamouflage: Boolean) {
        try {
            val label = if (isCamouflage) {
                activity.getString(R.string.app_name_calculator)
            } else {
                activity.getString(R.string.app_name)
            }
            val icon = if (isCamouflage) {
                R.drawable.ic_launcher_calculator
            } else {
                R.mipmap.ic_launcher
            }
            // Builder появился в Android 13. На 10–12 его класса нет вовсе: вызов
            // бросал NoClassDefFoundError — это Error, блок catch ниже его не
            // ловит, — и приложение падало в SplashActivity.onCreate, не успев
            // показать первый экран.
            val taskDescription = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ActivityManager.TaskDescription.Builder()
                    .setLabel(label)
                    .setIcon(icon)
                    // Этим цветом система заливает задачу, когда снимка нет
                    // (снимок запрещён или окно под FLAG_SECURE), в том числе при
                    // возврате до первого кадра. Без него брался светлый фон темы,
                    // и перед экраном замка вспыхивал белый экран.
                    .setBackgroundColor(Color.BLACK)
                    .build()
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                ActivityManager.TaskDescription(label, icon)
            } else {
                @Suppress("DEPRECATION")
                ActivityManager.TaskDescription(label, ContextCompat.getDrawable(activity, icon)?.toBitmap())
            }
            activity.setTaskDescription(taskDescription)
        } catch (e: Exception) {
            Timber.e(e, "LauncherAliasManager: не удалось обновить TaskDescription")
        }
    }
}
