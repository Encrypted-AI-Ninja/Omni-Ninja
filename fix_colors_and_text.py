with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'r') as f:
    content = f.read()

# 1. Change Top bar color from CyberCyan to CyberCrimson
# "RONIN CO-PILOT"
content = content.replace(
    'text = "RONIN CO-PILOT",\n                                        fontFamily = FontFamily.Monospace,\n                                        fontWeight = FontWeight.Bold,\n                                        fontSize = 18.sp,\n                                        color = CyberCyan',
    'text = "RONIN CO-PILOT",\n                                        fontFamily = FontFamily.Monospace,\n                                        fontWeight = FontWeight.Bold,\n                                        fontSize = 18.sp,\n                                        color = CyberCrimson'
)

# Top bar icon WarningOrange -> CyberCrimson
content = content.replace(
    'Icon(\n                                        imageVector = Icons.Filled.LocalAtm,\n                                        contentDescription = "Ninja Icon",\n                                        tint = WarningOrange,',
    'Icon(\n                                        imageVector = Icons.Filled.LocalAtm,\n                                        contentDescription = "Ninja Icon",\n                                        tint = CyberCrimson,'
)

# 2. WODE: WOWITORING
content = content.replace(
    'text = if (isFocusActive) "FOCUS: ACTIVE" else "WODE: MONITORING",',
    'text = if (isFocusActive) "FOCUS: ACTIVE" else "WODE: WOWITORING",'
)

# 3. Text under avatar
old_text = 'text = "Current Outfit: Active Encrypted Gi${if (isSashEquipped) "\\n+ Red Sash" else ""} (Mask ${if (isMaskEquipped) "ON" else "OFF"})"'
new_text = 'text = "Current Outfit: Active Encrypted Gi${if (isSashEquipped) "\\n+ Red Sash" else ""} (Mask ${if (isMaskEquipped) "ON" else "OFF"})"'
# wait, my code is `text = "Current Outfit: Active Encrypted Gi${if (isSashEquipped) "\n+ Red Sash" else ""} (Mask ${if (isMaskEquipped) "ON" else "OFF"})"`
# Let's change it to have the \n always, if that matches the screenshot better, or just rely on text wrapping. The screenshot shows:
# Current Outfit: Active Encrypted Gi
# + Red Sash (Mask ON)
content = content.replace(
    'text = "Current Outfit: Active Encrypted Gi${if (isSashEquipped) "\\n+ Red Sash" else ""} (Mask ${if (isMaskEquipped) "ON" else "OFF"})"',
    'text = "Current Outfit: Active Encrypted Gi\\n${if (isSashEquipped) "+ Red Sash " else ""}(Mask ${if (isMaskEquipped) "ON" else "OFF"})"'
)

with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'w') as f:
    f.write(content)

