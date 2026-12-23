package com.danilkinkin.buckwheat.agent.settings

// Tracks whether the chat sheet is on screen. A generation can outlive the sheet (the
// ChatViewModel is activity-scoped), so a finished answer posts a notification only when
// the user is no longer looking at the conversation.
object AgentChatVisibility {
    @Volatile
    var isVisible: Boolean = false
}
