import re

with open('app/src/main/java/com/example/NinjaOverlayService.kt', 'r') as f:
    content = f.read()

replacement_loop = """        // Musical Interlude Loop
        serviceScope.launch {
            while (isActive) {
                val delayMs = (30000L..60000L).random() - (musicalInterludeFrequency * 20000L).toLong()
                delay(delayMs.coerceAtLeast(15000L))
                playMusicalInterlude()
            }
        }

        // Nostalgia Loop
        serviceScope.launch {
            while (isActive) {
                val delayMs = (35000L..65000L).random() - (nostalgiaFrequency * 20000L).toLong()
                delay(delayMs.coerceAtLeast(10000L))
                if (nostalgiaEnabled) {
                    playNostalgiaInterlude()
                }
            }
        }"""

content = re.sub(r'\s*// Musical Interlude Loop.*?playMusicalInterlude\(\)\s*\}\s*\}', replacement_loop, content, flags=re.DOTALL)

replacement_methods = """    private fun playMusicalInterlude() {
        val generalSongs = listOf("Oops I did it again...", "Genie in a bottle...", "I will always love you...", "My heart will go on...")
        val song = generalSongs.random()
        Toast.makeText(this, "Ninja singing: $song", Toast.LENGTH_SHORT).show()
        tts.speak(song, TextToSpeech.QUEUE_FLUSH, null, null)
    }

    private fun playNostalgiaInterlude() {
        val nostalgiaSongs = listOf("I want it that way...", "Bye bye bye...", "Quit playing games with my heart", "Tearin up my heart", "Everybody, rock your body")
        val song = nostalgiaSongs.random()
        Toast.makeText(this, "Ninja singing (Nostalgia): $song", Toast.LENGTH_SHORT).show()
        tts.speak(song, TextToSpeech.QUEUE_FLUSH, null, null)
    }"""

content = re.sub(r'    private fun playMusicalInterlude\(\) \{.*?(?=    private fun|    override fun onBind)', replacement_methods + "\n\n", content, flags=re.DOTALL)

with open('app/src/main/java/com/example/NinjaOverlayService.kt', 'w') as f:
    f.write(content)
