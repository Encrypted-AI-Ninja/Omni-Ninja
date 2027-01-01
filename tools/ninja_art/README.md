# The ninja

The ninja in the app is never bent into a pose. He is always one of the user's own drawings, cut into a few layers:

* **Spiky hair** comes from his model sheet, `sheet.jpg`: the close-up, the front stand and the action pose.
* **Classic hood** comes from his medallion, `hood.png`.

What moves in the app is his head (the flat drawing is turned as if it was round, see `HeadWarp.kt`), his eyes and brows (`Eyes.kt`), the cloth, the throwing star and the
five bars of his voice (`VoiceBars.kt`). Everything is drawn on an ordinary canvas.

## From the drawings to the layers

The scripts run one after the other in a work folder. They need Python 3.11 or newer with `numpy`, `opencv-python` and `onnxruntime`.

1. `cut.py` cuts the figures out with [isnet-anime](https://github.com/SkyTNT/anime-segmentation) (Apache-2.0) and enlarges them with [Real-ESRGAN](https://github.com/xinntao/Real-ESRGAN) (BSD-3-Clause). Put both models into the work folder as `isnet.onnx` and `esr.onnx`.
2. `join.py` lays the sharp close-up over the head and the scarf of the front stand.
3. `face.py` takes his face apart: the skin with empty lids, his brows, his lashes, and an iris without its color.
4. `mask.py` paints the plain black mask.
5. `layers.py` cuts the front stand into layers.
6. `low.py` makes the low stance out of the action pose.
7. `hood.py` does the same for the hooded one.
8. `extra.py` takes the flying end of the scarf out of the action pose, and makes the two small portraits for the Dojo.

The results in `out` go into `app/src/main/assets/ninja/art`, together with the brows, the lashes and the iris. `layers.json` there is `a.json` and `b.json` in one: where each layer
lies on its drawing. The portraits `style_*.webp` go into `app/src/main/res/drawable-nodpi`.

To look at him in every mood and stance without a phone, run the tests with a folder for the pictures:

```bash
NINJA_ALBUM=/tmp/ninja ./gradlew :app:testDebugUnitTest --tests '*NinjaFigureTest.album'
```

## His own clips

Clips for the floating ninja, for example from Google Flow, are added in the Dojo under "His own moves". Nothing has to be built for that. A film should stand on plain green.

## His ready-made lines

`app/src/main/res/raw/quip_*.wav` were spoken by [Kokoro](https://huggingface.co/hexgrad/Kokoro-82M) (Apache-2.0), a mix of the voices `am_fenrir` and `am_onyx`.
`app/src/main/assets/ninja/quips.json` holds their mouth shapes, found by [Rhubarb Lip Sync](https://github.com/DanielSWolf/rhubarb-lip-sync) while the app was built.
