package com.dayflow.app.domain.model

data class DayflowTask(
    val id: String = java.util.UUID.randomUUID().toString(),
    val title: String,
    val completed: Boolean = false,
    val dueDate: String? = null,
    val sourceType: SourceType = SourceType.DEFAULT,
    val createdAt: Long = System.currentTimeMillis(),
    val dueMillis: Long? = null,
    val completedAt: Long? = null,
    /** Last time the due date was deliberately moved later. */
    val postponedAt: Long? = null,
    val postponeCount: Int = 0,
    /** Cleaned up: hidden from task lists, still counted by the weekly review. */
    val archived: Boolean = false
)
