package com.client.xvideos.common.imageenhancement

enum class Waifu2xNoiseLevel(val value: Int, val label: String) {
    Off(-1, "Без шумоподавления"),
    Level0(0, "Уровень 0"),
    Level1(1, "Уровень 1"),
    Level2(2, "Уровень 2"),
    Level3(3, "Уровень 3"),
    ;

    companion object {
        fun fromValue(value: Int): Waifu2xNoiseLevel = entries.firstOrNull { it.value == value } ?: Level1
    }
}
