# Keep Kotlin DSP and Compose entrypoints clean under R8 shrinking
-keepattributes SourceFile,LineNumberTable
-keep class com.ddvoicechanger.app.call.CallMonitorReceiver { *; }
-keep class com.ddvoicechanger.app.audio.VoiceForegroundService { *; }
