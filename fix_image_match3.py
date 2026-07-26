with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'r') as f:
    content = f.read()

start_marker = '                        }\n                    }\n\n                    \n\n                    Spacer(modifier = Modifier.height(16.dp))\n                    androidx.compose.material3.OutlinedCard('
end_marker = '                    }\n                }\n            }\n        }\n\n        item {\n            // Slang Lexicon List Header'

if start_marker in content and end_marker in content:
    start_idx = content.find(start_marker)
    end_idx = content.find(end_marker)
    
    # We want to keep `}\n                    }\n` from the start marker, and `                }\n            }\n        }\n\n        item {\n            // Slang Lexicon List Header` from the end marker.
    
    new_content = content[:start_idx + 42] + content[end_idx:]
    with open('app/src/main/java/com/example/ui/CompanionApp.kt', 'w') as f:
        f.write(new_content)
    print("Replaced successfully")
else:
    print("Markers not found")

