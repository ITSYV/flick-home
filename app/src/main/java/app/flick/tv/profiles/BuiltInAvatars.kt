package app.flick.tv.profiles

import app.flick.tv.BuildConfig
import app.flick.tv.R

internal data class BuiltInAvatar(val id: String, val title: String, val drawable: Int) {
    // Resource names remain stable when Android reassigns numeric IDs in an app update.
    val uri: String get() = "android.resource://${BuildConfig.APPLICATION_ID}/drawable/avatar_$id"
}

/** Original drawings that ship with the app, so choosing one needs no photo and no network. */
internal object BuiltInAvatars {
    val items = listOf(
        BuiltInAvatar("axolotl", "Axolotl", R.drawable.avatar_axolotl),
        BuiltInAvatar("owl", "Owl", R.drawable.avatar_owl),
        BuiltInAvatar("robot", "Robot", R.drawable.avatar_robot),
        BuiltInAvatar("octopus", "Octopus", R.drawable.avatar_octopus),
        BuiltInAvatar("dino", "Dino", R.drawable.avatar_dino),
        BuiltInAvatar("mushroom", "Mushroom", R.drawable.avatar_mushroom),
        BuiltInAvatar("rocket", "Rocket", R.drawable.avatar_rocket),
        BuiltInAvatar("cactus", "Cactus", R.drawable.avatar_cactus),
        BuiltInAvatar("whale", "Whale", R.drawable.avatar_whale),
        BuiltInAvatar("moon", "Moon", R.drawable.avatar_moon),
        BuiltInAvatar("mountain", "Mountains", R.drawable.avatar_mountain),
        BuiltInAvatar("vinyl", "Record", R.drawable.avatar_vinyl),
    )

    fun find(uri: String): BuiltInAvatar? = items.firstOrNull { it.uri == uri }
}
