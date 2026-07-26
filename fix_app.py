import re
with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'r') as f:
    content = f.read()

content = content.replace("var isOverlayRunning by remember { mutableStateOf(false) }", "val localCtx = androidx.compose.ui.platform.LocalContext.current\n                    var isOverlayRunning by remember { mutableStateOf(false) }")
content = content.replace("android.provider.Settings.canDrawOverlays(context)", "android.provider.Settings.canDrawOverlays(localCtx)")
content = content.replace("package:${context.packageName}", "package:${localCtx.packageName}")
content = content.replace("context.startActivity(intent)", "localCtx.startActivity(intent)")
content = content.replace("com.example.NinjaOverlayService.stopService(context)", "com.example.NinjaOverlayService.stopService(localCtx)")
content = content.replace("com.example.NinjaOverlayService.startService(context)", "com.example.NinjaOverlayService.startService(localCtx)")

with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'w') as f:
    f.write(content)
