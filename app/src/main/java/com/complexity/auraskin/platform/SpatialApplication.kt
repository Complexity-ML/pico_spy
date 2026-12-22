package com.complexity.auraskin.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.complexity.auraskin.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
