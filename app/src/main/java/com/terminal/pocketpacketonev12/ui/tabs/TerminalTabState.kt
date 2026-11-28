package com.terminal.pocketpacketonev12.ui.tabs

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class TerminalSessionTab(
    val id: String,
    val title: String,
    val transcript: StringBuilder = StringBuilder(),
    var hasUnread: Boolean = false,
    val isMheardTab: Boolean = false
)

class TerminalTabManager {
    var tabs by mutableStateOf(
        listOf(
            TerminalSessionTab(id = "main", title = "Main TNC", isMheardTab = false),
            TerminalSessionTab(id = "mheard", title = "MHEARD", isMheardTab = true)
        )
    )
    var selectedTabId by mutableStateOf("main")

    fun addTab(title: String): TerminalSessionTab {
        val newTab = TerminalSessionTab(id = System.currentTimeMillis().toString(), title = title)
        tabs = tabs + newTab
        selectedTabId = newTab.id
        return newTab
    }

    fun closeTab(id: String) {
        if (tabs.size <= 1) return
        val index = tabs.indexOfFirst { it.id == id }
        tabs = tabs.filter { it.id != id }
        if (selectedTabId == id) {
            selectedTabId = tabs.maxOfOrNull { it.id } ?: "main"
        }
    }

    fun appendToTab(id: String, text: String) {
        tabs = tabs.map { tab ->
            if (tab.id == id) {
                tab.transcript.append(text)
                if (selectedTabId != id) {
                    tab.hasUnread = true
                }
                tab.copy()
            } else {
                tab
            }
        }
    }

    fun markRead(id: String) {
        tabs = tabs.map { tab ->
            if (tab.id == id) {
                tab.hasUnread = false
                tab.copy()
            } else {
                tab
            }
        }
    }
}
