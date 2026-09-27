# Brand artwork

`arisaka-frog.svg` is the vector master traced from the supplied portrait with
VTracer 0.6.15. Its metadata records the source SHA-256 and tracing parameters.
The blog and web writer use this same SVG.

Android displays a 512 px lossless WebP exported from the SVG, avoiding the cost
of inflating and drawing 1,652 paths for a small icon. The PNG supplies the alpha
mask for Android 13 themed icons. Both are in `app/src/main/res/drawable-nodpi`.
Adaptive icon layers inset the artwork to 72 dp in the 108 dp canvas.

To regenerate with the three repositories beside each other, run from `arisaka.eth`
after installing its Node dependencies and Python 3.13 with `vtracer==0.6.15`:

```sh
python scripts/trace-brand.py portrait.png --writer ../arisaka.eth-workers/writer --android ../arisaka.eth-android
```

To render Android resources again from the existing SVG, run from `arisaka.eth`:

```sh
node scripts/render-brand.mjs ../arisaka.eth-android/artwork/arisaka-frog.svg ../arisaka.eth-android
```
