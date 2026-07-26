sed -i '/Spacer(modifier = Modifier.height(12.dp))/i \
                    Spacer(modifier = Modifier.height(16.dp))\n\
                    Text(\n\
                        text = "PERSONA CONFIGURATOR",\n\
                        fontFamily = FontFamily.Monospace,\n\
                        fontWeight = FontWeight.Bold,\n\
                        color = WarningOrange,\n\
                        fontSize = 12.sp,\n\
                        modifier = Modifier.align(Alignment.CenterHorizontally)\n\
                    )\n\
                    Spacer(modifier = Modifier.height(8.dp))\n\
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {\n\
                        Text("Bodily Noises", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp)\n\
                        Switch(checked = bodilyNoisesEnabled, onCheckedChange = { viewModel.toggleBodilyNoises(); com.example.NinjaOverlayService.bodilyNoisesEnabled = it })\n\
                    }\n\
                    if (bodilyNoisesEnabled) {\n\
                        androidx.compose.material3.Slider(value = bodilyNoiseFrequency, onValueChange = { viewModel.setBodilyNoiseFrequency(it); com.example.NinjaOverlayService.bodilyNoiseFrequency = it })\n\
                    }\n\
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {\n\
                        Text("Gibberish Banter", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp)\n\
                        Switch(checked = gibberishEnabled, onCheckedChange = { viewModel.toggleGibberish(); com.example.NinjaOverlayService.gibberishEnabled = it })\n\
                    }\n\
                    if (gibberishEnabled) {\n\
                        androidx.compose.material3.Slider(value = gibberishFrequency, onValueChange = { viewModel.setGibberishFrequency(it); com.example.NinjaOverlayService.gibberishFrequency = it })\n\
                    }\n\
                    Text("Beatboxing Frequency", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))\n\
                    androidx.compose.material3.Slider(value = beatboxFrequency, onValueChange = { viewModel.setBeatboxFrequency(it); com.example.NinjaOverlayService.beatboxFrequency = it })\n\
                    Text("Musical Interlude Frequency", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))\n\
                    androidx.compose.material3.Slider(value = musicalInterludeFrequency, onValueChange = { viewModel.setMusicalInterludeFrequency(it); com.example.NinjaOverlayService.musicalInterludeFrequency = it })\n\
                    Spacer(modifier = Modifier.height(16.dp))\n\
                    val context = androidx.compose.ui.platform.LocalContext.current\n\
                    var isOverlayRunning by remember { mutableStateOf(false) }\n\
                    Button(\n\
                        onClick = {\n\
                            if (!android.provider.Settings.canDrawOverlays(context)) {\n\
                                val intent = android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:${context.packageName}"))\n\
                                context.startActivity(intent)\n\
                            } else {\n\
                                if (isOverlayRunning) com.example.NinjaOverlayService.stopService(context) else com.example.NinjaOverlayService.startService(context)\n\
                                isOverlayRunning = !isOverlayRunning\n\
                            }\n\
                        },\n\
                        colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack),\n\
                        border = BorderStroke(1.dp, WarningOrange),\n\
                        modifier = Modifier.fillMaxWidth()\n\
                    ) {\n\
                        Text(if (isOverlayRunning) "STOP NINJA OVERLAY" else "ACTIVATE NINJA OVERLAY", fontFamily = FontFamily.Monospace, color = WarningOrange)\n\
                    }' app/src/main/java/com/example/ui/CompanionApp.kt
