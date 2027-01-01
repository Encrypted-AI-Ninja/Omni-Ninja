# The ninja

The ninja in the app is the one from his model sheet, `drawing/sheet.jpg`. The drawing itself lies over a body with bones, as a relief: one for
his front and one for his back, and they meet where he is drawn to end. So he looks like the drawing, and can still move, turn around and talk.

```bash
python build.py <MPFB data folder> <MakeHuman system assets> drawing ninja.glb
```

needs Python 3.11 or newer with `numpy`, `scipy` and `Pillow`, and writes `app/src/main/assets/ninja/ninja.glb`.

* `shell.py` makes the reliefs. `body.py` has what moves too much for a drawing: his hands, his heels, the ends of the scarf and of the headband, the sword and the throwing star.
* `moves.py` has his 15 movements.
* `human.py` reads MakeHuman's base mesh, its shapes and its skeleton: his proportions and his hands. All of them are CC0 (public domain).
  The data folder comes from the Blender extension [MPFB](https://extensions.blender.org/add-ons/mpfb/) 2.0.18, and only its data is used, none of its code.

The parts are called `shell`, `body`, `scarf`, `sword` and `star`. The app replaces the materials by name: `shell` is the drawing, `face` and `led` are two
pictures in front of his face that the app paints anew all the time (eyes and brows, and the lights on his mask; see `FacePainter.kt`), and `toon` and `ink` are for the rest.

## The pictures

The scripts in `drawing` make them out of the sheet, one after the other, in a work folder. They need `opencv-python` and `onnxruntime` as well.

1. `cut.py` cuts out the close-up and the full figure with [isnet-anime](https://github.com/SkyTNT/anime-segmentation) (Apache-2.0), and enlarges them with [Real-ESRGAN](https://github.com/xinntao/Real-ESRGAN) (BSD-3-Clause).
2. `join.py` lays the close-up over the head and the scarf of the full figure.
3. `layers.py` takes off what is modelled, and draws what the sheet does not show: his back, the back of his head and the trousers under the apron. Result: `drawing.webp`.
4. `face.py` takes his face apart: the skin with the mask, his brows, his lashes, and an iris without its color. Result: the folder `face`.

## The materials

`materials/*.mat` are compiled with `matc` from [Filament](https://github.com/google/filament/releases). Its version has to be that of the library in `gradle/libs.versions.toml`:

```bash
matc -p mobile -a opengl -Os -o ../../app/src/main/assets/ninja/shell.filamat materials/shell.mat
```

## His ready-made lines

`app/src/main/res/raw/quip_*.wav` were spoken by [Kokoro](https://huggingface.co/hexgrad/Kokoro-82M) (Apache-2.0), a mix of the voices `am_fenrir` and `am_onyx`.
`app/src/main/assets/ninja/quips.json` holds their mouth shapes, found by [Rhubarb Lip Sync](https://github.com/DanielSWolf/rhubarb-lip-sync) while the app was built.
