# The ninja's body

`app/src/main/assets/ninja/ninja.glb` is made by the scripts in this folder. They need Python 3.11 or newer with `numpy`, `scipy` and `Pillow`.

```bash
python build.py <MPFB data folder> <MakeHuman system assets> ninja.glb
python studio.py studio.env
```

* `human.py` reads MakeHuman's base mesh, its shapes and its skeleton. All of them are CC0 (public domain).
  The data folder comes from the Blender extension [MPFB](https://extensions.blender.org/add-ons/mpfb/) 2.0.18, and only its data is used, none of its code.
  The skin, the eyes, the teeth and the brows come from the [MakeHuman system assets](https://static.makehumancommunity.org/assets/assetpacks.html), CC0 as well.
* `head.py` has the face with 15 Oculus visemes and 10 expressions, the hood, the mask with its seam of light and the headband with the throwing star.
* `body.py` has the suit, the plates, the belt, the scarf and the sword. `looks.py` computes their pictures: woven cloth, forged carbon and brushed steel.
* `moves.py` has his 15 movements.
* `studio.py` computes the light around him.

The parts are called `face`, `hood`, `body`, `scarf`, `star`, `mask_up` and `mask_down`, so that the app can show one of the masks at a time.

## His ready-made lines

`app/src/main/res/raw/quip_*.wav` were spoken by [Kokoro](https://huggingface.co/hexgrad/Kokoro-82M) (Apache-2.0), a mix of the voices `am_fenrir` and `am_onyx`.
`app/src/main/assets/ninja/quips.json` holds their mouth shapes, found by [Rhubarb Lip Sync](https://github.com/DanielSWolf/rhubarb-lip-sync) while the app was built.
