# Brand artwork

The frog portrait (source PNG SHA-256
`5ccbbbeb3d7c7ab442ff29c466c69c2a00aaa93ffb687f2caadec3638049b4e5`) is exported as
compressed bitmaps by `arisaka.eth/scripts/render-brand.mjs`, which also writes the
blog and web writer copies.

Android displays a 512 px WebP. The PNG supplies the alpha mask for Android 13
themed icons. Both are in `app/src/main/res/drawable-nodpi`. Adaptive icon layers
inset the artwork to 72 dp in the 108 dp canvas.

To regenerate with the three repositories beside each other, run from `arisaka.eth`
after installing its Node dependencies:

```sh
node scripts/render-brand.mjs portrait.png --writer ../arisaka.eth-workers/writer --android ../arisaka.eth-android
```
