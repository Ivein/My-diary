package dev.mydiary

import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : DiaryActivity() {
    override fun driveAction(action: String) = Unit
}
