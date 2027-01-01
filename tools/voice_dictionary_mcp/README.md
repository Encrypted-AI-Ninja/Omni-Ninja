# The Living Voice Dictionary on your computer

The Ninja Seek keyboard learns which words your phone always hears wrong. It writes them into one file,
`living_voice_dictionary.json`. This small program lets Claude Desktop and Gemini on your computer use that file: they can look words up,
correct a dictated text, and add what they learn from you. What they add reaches your phone with its next sync.

The program opens this one file and nothing else. It has no account, sends nothing anywhere by itself and keeps no log of your texts.

## 1. Get the file onto your computer

On the phone: keyboard settings, LIVING VOICE DICTIONARY, OPEN THE DICTIONARY, then "YOUR COMPUTER".

- Pick a folder that is the same on your phone and on your computer, such as `08_OmniNinja_Proton_Bridge`, and tap SYNC NOW.
- If Android does not offer that folder, tap SHARE THE FILE and send it to Proton Drive or Google Drive. Then only the phone's words come
  to the computer. What the computer adds does not find its way back by itself.

On the computer, the file must lie in a folder that is really stored there. Some sync apps only show a file and load it when it is opened.
Choose "available offline" for it if your app has that.

## 2. Install the program

You need Python 3.11 or newer. Open a terminal in this folder:

    python3 -m venv venv
    venv/bin/python -m pip install -r requirements.txt
    venv/bin/python server.py --help

On some systems, the programs of the venv lie in `venv/Scripts` instead of `venv/bin`.

## 3. Claude Desktop

In Claude Desktop, open Settings, then Developer, then "Edit Config". That opens the folder with `claude_desktop_config.json`. Add this, with
the full paths on your computer:

    {
      "mcpServers": {
        "voice-dictionary": {
          "command": "/full/path/to/tools/voice_dictionary_mcp/venv/bin/python",
          "args": ["/full/path/to/tools/voice_dictionary_mcp/server.py"],
          "env": { "VOICE_DICTIONARY": "/full/path/to/08_OmniNinja_Proton_Bridge/living_voice_dictionary.json" }
        }
      }
    }

If there are other servers in the file already, only add the part that starts with `"voice-dictionary"`. Then quit Claude Desktop completely
and start it again. Try: "Fix this dictated text with my voice dictionary: ..."

Everything stays between Claude Desktop and this program. Of course, Claude sees the texts that you give it and the entries that it looks up.

## 4. Gemini's developer mode

Gemini runs at Google and not on your computer. So it can only use this program through a public https address, and that means: **for as long
as it runs, a part of your computer can be reached from the internet.** If you don't need that, stop here. Claude Desktop does without it.

Gemini's developer mode knows two kinds of servers: open ones, and ones with a full OAuth login. It can't send a simple token. That is why the
token is a part of the address here. **Treat the address like a password.**

1. Make a token and keep it: `venv/bin/python server.py --new-token`
2. Start the program with it. It only listens on this computer (127.0.0.1):

       VOICE_DICTIONARY_TOKEN=your-token venv/bin/python server.py /full/path/to/living_voice_dictionary.json --http --token-in-address

3. In a second terminal, start a tunnel. It gives your computer a public https address. With Cloudflare's free program `cloudflared`:

       cloudflared tunnel --url http://127.0.0.1:8765

   It prints an address such as `https://some-words.trycloudflare.com`. It is a new one each time.
4. Open <https://gemini.google.com/devmode>, choose "+ Create new" and enter `https://some-words.trycloudflare.com/your-token/mcp` as the MCP
   server URL. Gemini shows a warning about custom apps. Read it, and connect only if you are fine with it.
5. When you are done, stop both programs with Ctrl+C. Then nobody can reach anything any more.

What that means for your privacy:

- Google sees the texts that Gemini sends here and the entries that it gets back.
- The company that runs the tunnel could read everything that goes through it, the address with the token included.
- Whoever has the address can read your dictionary, and can add words that your phone will put into your texts after its next sync. If the
  address got into the wrong hands, stop the program and make a new token.

Programs that can send a token use `https://.../mcp` with the header `Authorization: Bearer your-token`. Without `--token-in-address`, that is
the only way in.

Without a token, the program only answers programs on this computer. It refuses to listen anywhere else, and it turns away what comes through a
tunnel.

## What the AIs can do

| Tool | What it does |
| --- | --- |
| `look_up` | Finds a phrase, by what was heard or by what was meant |
| `list_entries` | Lists the entries, the newest first |
| `fix_text` | Corrects a whole dictated text, says what it changed, and names sentences that are probably only the television |
| `save_entry` | Adds an entry or corrects it |
| `forget_entry` | Deletes an entry, here and on the phone |

The whole dictionary is also there as the resource `dictionary://living-voice-dictionary`.

Two programs can use the file at the same time. Each change waits for its turn (`living_voice_dictionary.json.lock` lies next to the file for
that moment), and the new version only takes the place of the old one when it is complete.

## The file

UTF-8, JSON. Times are milliseconds since 1970. Readers ignore fields that they don't know. A change that older readers can't understand gets a
new `version`, and a reader leaves a file with a higher version alone.

    {
      "format": "living_voice_dictionary",
      "version": 1,
      "cleared": 0,
      "entries": [
        {
          "heard": "spiral",
          "meant": "squirrel",
          "context": "mascot tree",
          "anywhere": false,
          "typed": false,
          "by_hand": 2,
          "by_ai": 0,
          "undone": 0,
          "kept": 0,
          "used": 1767225600000,
          "changed": 1767225600000
        }
      ],
      "noise": [{ "line": "get on the ground", "on": true, "changed": 0 }],
      "gone": [{ "id": "0123456789abcdef0123456789abcdef", "changed": 1767225600000 }]
    }

| Field | Meaning |
| --- | --- |
| `cleared` | When the whole dictionary was emptied. Entries that changed before that are gone |
| `heard` | What the speech service writes: small letters, straight apostrophes, one space between words, no other signs |
| `meant` | What the user said, as it is to be written |
| `context` | A few words, one of which has to stand within five words of it, unless `anywhere` is true |
| `typed` | The user or an AI has written the entry down, instead of it being learned |
| `by_hand`, `by_ai` | How often the user or the keyboard's FIX VOICE has corrected it |
| `undone` | How often the replacement was taken back |
| `kept` | How often the user let the words stand as they were heard |
| `noise` | Sentences that are only the television. `on` is false if the user wants to have the line after all |
| `gone` | What was deleted. Only a fingerprint: the first 32 hex digits of the SHA-256 of `heard`, a line break and `meant`, both in the form of `heard`. For a noise line: of `noise`, a line break and the line |

An entry is used when `by_hand + by_ai + (4 if typed) - 2 * undone` is at least 2 and it is typed, or was corrected twice and at least once by
hand, or three times by the AI, and when it is right `anywhere` or its `context` fits.

Two versions of the file become one like this: all entries of both, of two versions of an entry the one with the later `changed`, and without
what is in `gone` with the same time or a later one.

Limits: 800 entries, 100 noise lines, 1,000 deletions, 80 letters for `heard`, 200 for `meant`, 40 for `context`, 120 for a noise line.

Entries that hold numbers, addresses or keys, and those that the user keeps on the phone, are not in the file. If an AI adds such an entry,
the phone takes it in and then takes it out of the file.

## Tests

    venv/bin/python -m unittest

The tests start the program as Claude Desktop does and use every tool, and they check that nobody gets in over HTTP without the token.
`test_dictionary.json` is read by the tests of the app, too, so that both sides always agree.

The program uses the official Python SDK of the Model Context Protocol, `mcp` (MIT License).
