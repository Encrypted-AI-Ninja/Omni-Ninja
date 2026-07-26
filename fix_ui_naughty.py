with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'r') as f:
    content = f.read()

target = """                            Text(
                                text = "PERSONA CONFIGURATOR",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = WarningOrange,
                                fontSize = 12.sp,
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {"""

replacement = """                            Text(
                                text = "PERSONA CONFIGURATOR",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = WarningOrange,
                                fontSize = 12.sp,
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Naughty Mode (Rude Banter & Noises)", color = WarningOrange, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                                Switch(checked = naughtyModeEnabled, onCheckedChange = { viewModel.toggleNaughtyMode(); com.example.NinjaOverlayService.naughtyModeEnabled = it })
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {"""

if target in content:
    content = content.replace(target, replacement)
    with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'w') as f:
        f.write(content)
    print("Replaced successfully")
else:
    print("Target not found")
