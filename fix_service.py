import re

with open('app/src/main/java/com/example/NinjaOverlayService.kt', 'r') as f:
    content = f.read()

content = content.replace("var musicalInterludeFrequency = 0.5f", "var musicalInterludeFrequency = 0.5f\n        var nostalgiaEnabled = false")

replacement_interlude = """private fun playMusicalInterlude() {
        val generalSongs = listOf("Oops I did it again...", "Genie in a bottle...", "I will always love you...", "My heart will go on...")
        val nostalgiaSongs = listOf("I want it that way...", "Bye bye bye...", "Quit playing games with my heart", "Tearin up my heart", "Everybody, rock your body")
        
        val song = if (nostalgiaEnabled && Math.random() > 0.2) {
            nostalgiaSongs.random()
        } else if (nostalgiaEnabled) {
            generalSongs.random()
        } else {
            (generalSongs + nostalgiaSongs).random()
        }
        
        Toast.makeText(this, "Ninja singing: $song", Toast.LENGTH_SHORT).show()
        tts.speak(song, TextToSpeech.QUEUE_FLUSH, null, null)
    }"""

content = re.sub(r'private fun playMusicalInterlude\(\)\s*\{[^}]*\}', replacement_interlude, content)

with open('app/src/main/java/com/example/NinjaOverlayService.kt', 'w') as f:
    f.write(content)
