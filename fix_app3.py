with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'r') as f:
    content = f.read()

replacement = """                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text("90s Boy Band Nostalgia", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        Switch(checked = nostalgiaEnabled, onCheckedChange = { viewModel.toggleNostalgia(); com.example.NinjaOverlayService.nostalgiaEnabled = it })
                    }
                    if (nostalgiaEnabled) {
                        Text("Nostalgia Frequency", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                        androidx.compose.material3.Slider(value = nostalgiaFrequency, onValueChange = { viewModel.setNostalgiaFrequency(it); com.example.NinjaOverlayService.nostalgiaFrequency = it })
                    }
"""

content = content.replace('                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {\n                        Text("90s Boy Band Nostalgia", color = MutedSlate, fontFamily = FontFamily.Monospace, fontSize = 12.sp)\n                        Switch(checked = nostalgiaEnabled, onCheckedChange = { viewModel.toggleNostalgia(); com.example.NinjaOverlayService.nostalgiaEnabled = it })\n                    }\n', replacement)

with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'w') as f:
    f.write(content)
