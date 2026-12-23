package com.danilkinkin.buckwheat.notifications

// Android identifies a posted notification by (tag, id): two producers that pick the
// same id silently overwrite or cancel each other's notification. Every producer gets
// its own disjoint range here and ids are never reused across features:
//   voice widget 301/401 - budget alert 400 - proactive alerts 1101..1106
//   local AI 1201/1202 - savings milestones 3100 + goal id
object NotificationIds {
    const val BUDGET_ALERT = 400

    const val VOICE_LISTENING = 401
    const val VOICE_RESULT = 301

    const val PROACTIVE_PERIOD_STARTED = 1101
    const val PROACTIVE_RECURRING_TOMORROW = 1102
    const val PROACTIVE_BACKUP_REMINDER = 1103
    const val PROACTIVE_PENDING_CAPTURES = 1104
    const val PROACTIVE_NO_SPEND_STREAK = 1106

    // One id per goal so a milestone on one goal does not replace another goal's.
    const val PROACTIVE_SAVINGS_MILESTONE_BASE = 3100
    const val PROACTIVE_SAVINGS_MILESTONE_RANGE = 100

    const val LOCAL_AI_ANSWER = 1201
    const val LOCAL_AI_MODEL = 1202
}
