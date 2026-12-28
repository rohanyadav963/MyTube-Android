package com.mytube.copy.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "search_history",
    indices = [Index(value = ["searchedAtTimestamp"])]
)
data class SearchHistoryEntity(
    @PrimaryKey
    val query: String,
    val searchedAtTimestamp: Long
)
