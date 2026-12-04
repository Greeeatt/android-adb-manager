package com.greeeatt.adbmanager.model

import android.graphics.drawable.Drawable

data class AppEntry(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val apkSizeBytes: Long,
    val firstInstallTime: Long,
    val isSystem: Boolean,
    val enabled: Boolean,
    val icon: Drawable
)

enum class AppFilter(val title: String) {
    ALL("Все"),
    USER("Пользовательские"),
    SYSTEM("Системные"),
    DISABLED("Отключённые")
}

enum class AppAction(val title: String) {
    FREEZE("Заморозить"),
    ENABLE("Разморозить"),
    CLEAR_DATA("Очистить данные"),
    UNINSTALL("Удалить для пользователя"),
    RESTORE("Восстановить пакет"),
    EXTRACT("Извлечь APK")
}

enum class Recommendation(val title: String, val detail: String) {
    PROTECTED("Не трогать", "Компонент Android, от которого зависит работа системы"),
    CAUTION("С осторожностью", "Вендорный или интеграционный пакет: проверьте его назначение"),
    UNKNOWN("Нет проверенной оценки", "Безопасность удаления зависит от модели и прошивки")
}

object DebloatAdvisor {
    private val protected = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.packageinstaller",
        "com.google.android.gms",
        "com.android.providers.settings",
        "com.android.providers.media"
    )

    private val cautionPrefixes = listOf(
        "com.facebook.",
        "com.samsung.android.",
        "com.miui.",
        "com.oplus.",
        "com.google.android."
    )

    fun recommendation(packageName: String): Recommendation = when {
        packageName in protected -> Recommendation.PROTECTED
        cautionPrefixes.any { packageName.startsWith(it) } -> Recommendation.CAUTION
        else -> Recommendation.UNKNOWN
    }
}
