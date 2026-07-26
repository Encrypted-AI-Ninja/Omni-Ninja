with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'r') as f:
    content = f.read()

replacement = """                    Text("Musical Interlude Frequency", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    androidx.compose.material3.Slider(value = musicalInterludeFrequency, onValueChange = { viewModel.setMusicalInterludeFrequency(it); com.example.NinjaOverlayService.musicalInterludeFrequency = it })
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text("90s Boy Band Nostalgia", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        Switch(checked = nostalgiaEnabled, onCheckedChange = { viewModel.toggleNostalgia(); com.example.NinjaOverlayService.nostalgiaEnabled = it })
                    }
"""

content = content.replace('                    Text("Musical Interlude Frequency", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))\n                    androidx.compose.material3.Slider(value = musicalInterludeFrequency, onValueChange = { viewModel.setMusicalInterludeFrequency(it); com.example.NinjaOverlayService.musicalInterludeFrequency = it })\n', replacement)

with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'w') as f:
    f.write(content)
