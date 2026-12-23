package com.danilkinkin.buckwheat.di

import androidx.room.TypeConverter
import com.danilkinkin.buckwheat.data.entities.CategorySource
import java.math.BigDecimal
import java.util.*

class RoomConverters {
    @TypeConverter
    fun dateToDateStamp(input: Date): Long = input.time

    @TypeConverter
    fun dateStampToCalendar(input: Long): Date = Date(input)

    @TypeConverter
    fun bigDecimalToString(input: BigDecimal): String = input.toPlainString()

    @TypeConverter
    fun stringToBigDecimal(input: String): BigDecimal = input.toBigDecimalOrNull() ?: run {
        // Keep reading (one corrupt row must not kill the whole query) but leave a trace:
        // a silent ZERO made corruption look like a real 0 amount.
        android.util.Log.e("RoomConverters", "Corrupt money value in database: '$input'")
        BigDecimal.ZERO
    }

    // Category provenance (F13). The stored name is the enum name; an unknown value from
    // a newer schema reads as null ("unknown") instead of failing the whole row.
    @TypeConverter
    fun categorySourceToString(input: CategorySource?): String? = input?.name

    @TypeConverter
    fun stringToCategorySource(input: String?): CategorySource? = CategorySource.fromStored(input)
}