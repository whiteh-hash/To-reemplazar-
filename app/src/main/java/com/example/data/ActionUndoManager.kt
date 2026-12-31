package com.example.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UndoAction(
    val id: String,
    val label: String,
    val revertTool: String,
    val revertArgsJson: String,
    val createdAt: Long = System.currentTimeMillis()
)

class ActionUndoManager {
    private val _latestUndo = MutableStateFlow<UndoAction?>(null)
    val latestUndo: StateFlow<UndoAction?> = _latestUndo.asStateFlow()

    fun push(label: String, revertTool: String, revertArgsJson: String) {
        _latestUndo.value = UndoAction(
            id = "undo_${System.currentTimeMillis()}",
            label = label,
            revertTool = revertTool,
            revertArgsJson = revertArgsJson
        )
    }

    fun pop(): UndoAction? {
        val current = _latestUndo.value
        _latestUndo.value = null
        return current
    }

    fun clear() {
        _latestUndo.value = null
    }
}
