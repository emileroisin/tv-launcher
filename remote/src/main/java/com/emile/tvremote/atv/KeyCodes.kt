package com.emile.tvremote.atv

/** Codes des touches Android envoyés à la TV (mêmes valeurs que android.view.KeyEvent). */
object KeyCodes {
    const val HOME = 3
    const val BACK = 4
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val DPAD_CENTER = 23
    const val VOLUME_UP = 24
    const val VOLUME_DOWN = 25
    const val POWER = 26
    const val ENTER = 66
    const val DEL = 67
    const val MENU = 82
    const val MEDIA_PLAY_PAUSE = 85
    const val MEDIA_NEXT = 87
    const val MEDIA_PREVIOUS = 88
    const val MEDIA_REWIND = 89
    const val MEDIA_FAST_FORWARD = 90
    const val MEDIA_PLAY = 126
    const val MEDIA_PAUSE = 127
    const val VOLUME_MUTE = 164
    const val SETTINGS = 176
    const val TV_INPUT = 178
}

/** Sens de l'appui : court, ou début/fin d'appui long. */
object KeyDirection {
    const val START_LONG = 1
    const val END_LONG = 2
    const val SHORT = 3
}
