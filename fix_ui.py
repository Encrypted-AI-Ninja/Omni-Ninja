with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'r') as f:
    content = f.read()

target = """                    Text(
                        text = "PERSONA CONFIGURATOR",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = WarningOrange,
                        fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Bodily Noises", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        Switch(checked = bodilyNoisesEnabled, onCheckedChange = { viewModel.toggleBodilyNoises(); com.example.NinjaOverlayService.bodilyNoisesEnabled = it })
                    }
                    if (bodilyNoisesEnabled) {
                        androidx.compose.material3.Slider(value = bodilyNoiseFrequency, onValueChange = { viewModel.setBodilyNoiseFrequency(it); com.example.NinjaOverlayService.bodilyNoiseFrequency = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Gibberish Banter", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        Switch(checked = gibberishEnabled, onCheckedChange = { viewModel.toggleGibberish(); com.example.NinjaOverlayService.gibberishEnabled = it })
                    }
                    if (gibberishEnabled) {
                        androidx.compose.material3.Slider(value = gibberishFrequency, onValueChange = { viewModel.setGibberishFrequency(it); com.example.NinjaOverlayService.gibberishFrequency = it })
                    }
                    Text("Beatboxing Frequency", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    androidx.compose.material3.Slider(value = beatboxFrequency, onValueChange = { viewModel.setBeatboxFrequency(it); com.example.NinjaOverlayService.beatboxFrequency = it })
                    Text("Musical Interlude Frequency", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    androidx.compose.material3.Slider(value = musicalInterludeFrequency, onValueChange = { viewModel.setMusicalInterludeFrequency(it); com.example.NinjaOverlayService.musicalInterludeFrequency = it })
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text("90s Boy Band Nostalgia", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        Switch(checked = nostalgiaEnabled, onCheckedChange = { viewModel.toggleNostalgia(); com.example.NinjaOverlayService.nostalgiaEnabled = it })
                    }
                    if (nostalgiaEnabled) {
                        Text("Nostalgia Frequency", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                        androidx.compose.material3.Slider(value = nostalgiaFrequency, onValueChange = { viewModel.setNostalgiaFrequency(it); com.example.NinjaOverlayService.nostalgiaFrequency = it })
                    }"""

replacement = """                    androidx.compose.material3.OutlinedCard(
                        colors = androidx.compose.material3.CardDefaults.outlinedCardColors(containerColor = CarbonBlack),
                        border = BorderStroke(1.dp, MutedSlate.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "PERSONA CONFIGURATOR",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = WarningOrange,
                                fontSize = 12.sp,
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Bodily Noises", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                                Switch(checked = bodilyNoisesEnabled, onCheckedChange = { viewModel.toggleBodilyNoises(); com.example.NinjaOverlayService.bodilyNoisesEnabled = it })
                            }
                            if (bodilyNoisesEnabled) {
                                androidx.compose.material3.Slider(value = bodilyNoiseFrequency, onValueChange = { viewModel.setBodilyNoiseFrequency(it); com.example.NinjaOverlayService.bodilyNoiseFrequency = it })
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Gibberish Banter", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                                Switch(checked = gibberishEnabled, onCheckedChange = { viewModel.toggleGibberish(); com.example.NinjaOverlayService.gibberishEnabled = it })
                            }
                            if (gibberishEnabled) {
                                androidx.compose.material3.Slider(value = gibberishFrequency, onValueChange = { viewModel.setGibberishFrequency(it); com.example.NinjaOverlayService.gibberishFrequency = it })
                            }
                            Text("Beatbox Intensity (Freq)", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                            androidx.compose.material3.Slider(value = beatboxFrequency, onValueChange = { viewModel.setBeatboxFrequency(it); com.example.NinjaOverlayService.beatboxFrequency = it })
                            Text("Musical Interlude Frequency", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                            androidx.compose.material3.Slider(value = musicalInterludeFrequency, onValueChange = { viewModel.setMusicalInterludeFrequency(it); com.example.NinjaOverlayService.musicalInterludeFrequency = it })
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                Text("90s Boy Band Nostalgia", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                                Switch(checked = nostalgiaEnabled, onCheckedChange = { viewModel.toggleNostalgia(); com.example.NinjaOverlayService.nostalgiaEnabled = it })
                            }
                            if (nostalgiaEnabled) {
                                Text("Nostalgia Frequency (*NSYNC/BSB)", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                                androidx.compose.material3.Slider(value = nostalgiaFrequency, onValueChange = { viewModel.setNostalgiaFrequency(it); com.example.NinjaOverlayService.nostalgiaFrequency = it })
                            }
                        }
                    }"""

if target in content:
    content = content.replace(target, replacement)
    with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'w') as f:
        f.write(content)
    print("Replaced successfully")
else:
    print("Target not found")

