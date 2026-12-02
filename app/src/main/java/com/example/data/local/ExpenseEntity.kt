package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.ExpenseCategory
import com.example.domain.ExpenseEntry

@Entity(tableName = "expenses")
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val categoryName: String,
    val amountBrl: Double,
    val note: String = "",
    val timestampMillis: Long
) {
    fun toDomain(): ExpenseEntry {
        val cat = ExpenseCategory.entries.firstOrNull { it.name == categoryName } ?: ExpenseCategory.OTHER
        return ExpenseEntry(
            id = id,
            category = cat,
            amountBrl = amountBrl,
            note = note,
            timestampMillis = timestampMillis
        )
    }

    companion object {
        fun fromDomain(entry: ExpenseEntry): ExpenseEntity = ExpenseEntity(
            id = entry.id,
            categoryName = entry.category.name,
            amountBrl = entry.amountBrl,
            note = entry.note,
            timestampMillis = entry.timestampMillis
        )
    }
}
