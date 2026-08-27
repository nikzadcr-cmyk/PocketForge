package com.pocketforge.app.data.db

import androidx.room.TypeConverter

class Converters {
    @TypeConverter
    fun listFromString(value: String?): List<String> =
        if (value.isNullOrBlank()) emptyList() else value.split('\u001F')

    @TypeConverter
    fun listToString(list: List<String>?): String = list?.joinToString("\u001F") ?: ""
}
