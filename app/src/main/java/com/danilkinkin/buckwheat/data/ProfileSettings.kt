package com.danilkinkin.buckwheat.data

/**
 * The user's local profile choices. Purely cosmetic and device-local: the name feeds the
 * greeting, the avatar id picks a built-in picture and the background colour tints it.
 * [backgroundColor] is an ARGB value, 0 meaning "use the theme colour".
 */
data class ProfileSettings(
    val name: String = "",
    val avatarId: Int = 0,
    val backgroundColor: Int = 0,
    val bio: String = "",
)
