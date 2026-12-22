package com.uphill.app.platform

/** This system's file in every GitHub release. Installed apps look for these exact names, so they must not change. */
val INSTALLER: String = when {
    !IS_MAC -> "Uphill-Windows.exe"
    System.getProperty("os.arch") == "aarch64" -> "Uphill-Mac-Apple-Silicon.dmg"
    else -> "Uphill-Mac-Intel.dmg"
}
