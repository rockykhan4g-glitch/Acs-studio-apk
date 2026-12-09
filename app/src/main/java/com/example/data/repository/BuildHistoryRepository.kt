package com.example.data.repository

import com.example.data.db.BuildHistoryDao
import com.example.data.db.BuildHistoryEntity
import kotlinx.coroutines.flow.Flow

class BuildHistoryRepository(private val dao: BuildHistoryDao) {
    val allBuilds: Flow<List<BuildHistoryEntity>> = dao.observeAll()

    suspend fun recordBuild(entry: BuildHistoryEntity): Long = dao.insert(entry)

    suspend fun deleteBuild(id: Long) = dao.deleteById(id)

    suspend fun clearHistory() = dao.clearAll()
}
