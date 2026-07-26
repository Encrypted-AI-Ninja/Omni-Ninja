import re

with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'r') as f:
    content = f.read()

# 1. Remove POSTURE text block
posture_block_regex = r'\s*Spacer\(modifier = Modifier\.height\(10\.dp\)\)\s*Text\(\s*text = if \(profile\.stressLevel == "Overwhelmed" \|\| profile\.stressLevel == "Frustrated"\) "POSTURE: PASSIVE MEDITATION \(Quiet Guard\)" else "POSTURE: ALERT & PROACTIVE ASSISTANT",\s*fontFamily = FontFamily\.Monospace,\s*fontSize = 11\.sp,\s*fontWeight = FontWeight\.Bold,\s*color = if \(profile\.stressLevel == "Overwhelmed" \|\| profile\.stressLevel == "Frustrated"\) WarningOrange else CyberCyan\s*\)'

content = re.sub(posture_block_regex, '', content, flags=re.DOTALL)

# 2. Remove Persona Configurator + Overlay Button + Practice Quiz from DojoTab
gear_config_end_regex = r'(\s*Text\(if \(isSashEquipped\) "REMOVE RED SASH" else "EQUIP RED SASH", fontFamily = FontFamily\.Monospace, fontSize = 10\.sp, color = MutedSlate\)\s*\}\s*\})(\s*androidx\.compose\.material3\.OutlinedCard\(.*?if \(quizCard == null\) \{.*?\}\s*\}\s*)\}'

match = re.search(gear_config_end_regex, content, flags=re.DOTALL)
if match:
    # We replace with just the first capture group (the end of the gear config row) 
    # followed by `}` (closing the column of the card)
    content = content.replace(match.group(0), match.group(1) + "\n                }")
    print("UI removed successfully.")
else:
    print("Match not found.")

with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'w') as f:
    f.write(content)
