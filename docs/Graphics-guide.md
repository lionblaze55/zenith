# Graphics

How the sky gets drawn, for someone who hasn't used OpenGL before. It ends with how to write a part
of your own, how to see what you're doing without a phone, and what to check when nothing shows up.

If you want the whole subject, [Learn OpenGL](https://learnopengl.com/Getting-started/Hello-Triangle)
is a good free book. This page only covers what Zenith uses.

## The idea

A phone's graphics chip (the GPU) does two things, very fast:

1. It takes a list of **vertices** (corner points), and works out where on the screen each one goes.
2. It fills in the triangles between them, working out a colour for every **pixel**.

You write a small program for each step, in a language called GLSL. The **vertex shader** runs once
per vertex and sets `gl_Position`. The **fragment shader** runs once per pixel and sets
`fragColor`. The two together are a `Program`.

What goes into them:

| In GLSL | What it is | In Kotlin |
|---|---|---|
| `in vec3 aPos` (vertex shader) | a value that's different for each vertex | the numbers in a `Mesh` |
| `uniform float uDensity` | a value that's the same for the whole drawing | `program.set("uDensity", ...)` |
| `uniform sampler2D uTex` | a picture | `paint.bind(0, texture)` and `program.setInt("uTex", 0)` |
| `out`/`in vec2 vLocal` | passed from the vertex to the fragment shader, blended in between | |

The first letter says which is which: `a` for attributes, `u` for uniforms, `v` for values handed on.

The shaders are at the bottom of each file in `render/pass/`, as text in Kotlin strings.

## From a direction to the screen

Everything on the sky is stored as a direction: an arrow of length 1 from you towards the star, as
`x, y, z`. It takes four steps to turn that into a place on the screen.

```
 J2000 direction          fixed to the stars; what the catalogs use
    |  uWorld             turned by the Earth: your place and the time
    v
 horizon direction        x east, y north, z up
    |  refraction         lifted a little by the air
    |  uView              turned to where you're looking
    v
 camera direction         x right, y up, -z ahead
    |  projection
    v
 place on the screen
```

`uWorld` and `uView` are matrices that turn directions. In a vertex shader, all of it is one line:

```
gl_Position = projectCam(toCamera(aPos));
```

Both functions come from `GLSL_PROJECTION` in `ShaderParts.kt`. `Projector.kt` does exactly the same
in Kotlin, to place names and to find what you tapped. If you change one, change the other, or taps
will miss their stars.

The projection is **stereographic**, which keeps shapes true even in very wide views: a circle on
the sky stays a circle on the screen. The comment in `Projector.kt` has the sum.

## A pass

A pass is a class that draws one part of the picture. `SkyRenderer.draw` calls them in order, back
to front, each painting over the ones before.

They all have the same shape. This is a whole one, cut down:

```
internal class GroundPass(private val paint: Painter) {
    // 1. Made once: compile the shaders, and upload any vertices.
    private val program = Program(paint.gl, FULLSCREEN_VS, GROUND_FS)

    fun draw(f: Frame) {
        // 2. Nothing to do? Stop as early as possible.
        if (!f.layers.ground) return
        // 3. Say how the colours combine with what's there.
        paint.blend(Blend.OVER)
        // 4. Start the shaders and send them their values.
        program.begin(f)
        program.projectScreen(f)
        program.set("uOpacity", f.look.groundOpacity)
        // 5. Draw.
        paint.fullscreen.draw(Gl.TRIANGLES)
    }
}
```

`Frame` (always called `f`) has what a pass may want to know: the settings (`f.layers`, `f.look`),
the zoom (`f.fov`), where the Sun is (`f.sunAlt`), how dark it is (`f.day`), the projection
(`f.proj`) and the size of the screen.

## Three kinds of pass

**Everything on the screen.** The sky and the ground cover the lot, so there's nothing to place. They
draw one triangle bigger than the screen (`paint.fullscreen`), and the fragment shader works
backwards: `horizonDir(vNdc)` in `GLSL_SCREEN_TO_SKY` gives the direction of the sky behind each
pixel. Copy `GroundPass`.

**Lots of small things.** Stars, symbols and lines are placed by the vertex shader. Stars are
`Gl.POINTS`: one vertex each, which the GPU makes into a square of `gl_PointSize` pixels. Symbols and
lines are two triangles each. Their vertices never change, so they're uploaded once, and one `draw`
call does them all. Copy `MarkerPass`.

**One thing with a lot of detail.** A planet or a star up close is a square on the screen, and the
fragment shader works out which point of the ball each pixel shows. Copy `BodyPass`.

[Something new to draw](How-to-change-things.md#something-new-to-draw) is a complete example of the
first kind.

## Colours

Colours are red, green, blue and alpha (how solid), from 0 to 1. Three things to know:

- **They're premultiplied.** A shader ends with `vec4(colour * a, a)`, not `vec4(colour, a)`. Get this
  wrong and see-through edges come out too bright.
- **The blending says what happens where something is there already.** `Blend.OVER` covers it, by the
  alpha. `Blend.ADD` adds to it, like light, so use it for things that glow (the alpha doesn't count
  then). `Blend.NONE` replaces it.
- **Every pass sets its own blending**, right before drawing. OpenGL keeps settings from one draw to
  the next, so a pass that forgets gets whatever the last one used, and that depends on what's on
  screen. `RendererTest` checks this.

End every fragment shader with `applyMode(colour)`. That's what makes it red in night vision.

Dark gradients show steps, because a screen has only 256 levels of each colour. Adding
`dither(gl_FragCoord.xy) / 255.0` hides them.

## Sizes

A pixel is a different size on every phone. For things with a fixed size, multiply dp by `f.density`
(pixels per dp; 160 dp are an inch). For things that grow as you zoom in, use the projection:
`f.proj.pxPerRadian` is how many pixels a radian is in the middle of the screen, and
`f.proj.pxPerRadianAt` elsewhere.

## Fading out near a star

When you zoom into a star, the rest of the sky fades away. A new pass has to take part: multiply its
alpha by `f.keep` (1 normally, 0 right up close), or by `f.lineFade`, which also makes it fainter by
day. If you forget, your new thing hangs in front of Betelgeuse.

## Pictures

`Textures.load` reads a picture from `app/src/main/assets/` and uploads it. Do that when the pass is
made, not in `draw`. Large pictures take a noticeable moment, so load them in the background as
`ArtPass` does: `inBackground` decodes, and `update`, called once per frame, uploads what's ready.
Uploading has to happen on the GL thread.

Ask for `mipmaps` if a picture is ever shown much smaller than it is. Without them it shimmers.

## Order

What's drawn later covers what's drawn before. The order in `SkyRenderer.draw` is: sky, drawings,
lines, symbols, stars, streaks, star up close, planets, ground, selection, names. There's no depth
testing; nothing else decides what's in front.

## Seeing it without a phone

This draws a set of scenes with the real renderer into `sky/build/screens/`:

```
./gradlew :sky:test -Psky --tests "*SkyShotTest*"
```

It needs Linux (on Windows, that includes Ubuntu in WSL) and Mesa:
`sudo apt install libegl1 libgles2 libegl-mesa0 libgl1-mesa-dri`. On a Mac, push to GitHub and let the
**Screenshots** workflow do it; the pictures end up on the `screenshots` branch.

For a scene of your own, add a line to `renderScenes` in `SkyShotTest.kt`:

```
shot("test", FrameInput(Camera.lookAt(180.0, 30.0), 60.0, summer, arizona, Layers(), Look()))
```

That's looking south, 30° up, 60° across. Save the pictures before a change and compare after: it's
the best way to notice that you've broken something else.

## When it doesn't show up

Work through these in order.

1. Is `draw` reached? Put `println("here")` in it and look in Logcat.
2. Does the shader compile? If not, Zenith shows a page with the compiler's message and a line
   number. Lines are counted from the `#version` line of the finished shader, shared parts included.
3. Is it drawn, but in the wrong colour? End the fragment shader with
   `fragColor = vec4(1.0, 0.0, 0.0, 1.0);`. If red appears, the problem is the colour, not the place.
4. Is it in the wrong place? Try it with a direction you know, like the Pole Star: right ascension
   38°, declination +89.3°.
5. Is it covered? Move its line to the end of `SkyRenderer.draw` for a moment.
6. Is a uniform missing? OpenGL ignores a wrong name without a word. `RendererTest` finds those:
   `./gradlew :sky:test`.

To look at a number, turn it into a colour: `fragColor = vec4(vec3(x), 1.0)` shows `x` from black (0)
to white (1).

If it works on your phone and not on someone else's, the usual reasons are a number too large for
their GPU (keep `sin` and `fract` arguments under a few thousand), dividing by zero, `pow` of a
negative number, and reserved words such as `sample`, `filter`, `input` and `half` used as names.

## Keeping it fast

At 120 frames a second there are 8 milliseconds for everything. What costs:

- **Pixels.** A fragment shader over the whole screen runs millions of times per frame, so a sum there
  costs a thousand times what it costs anywhere else. Stop early for pixels that don't need it, as
  `SkyPass` does below the horizon.
- **Draw calls.** Each `mesh.draw` has a fixed cost. Put things that look alike in one mesh.
- **Making objects in `draw`.** Java has to clean them up later, and that shows as a stutter. Reuse
  lists, as the passes do with `FloatList`.

Things that don't matter: how many vertices (100,000 is nothing), and how much is done once at the
start.

To measure, record a system trace with the **Profiler** in Android Studio and look at the row called
GLThread. Measure a release build, because debug builds are several times slower. To compare two
versions of a shader, the sky renders above are enough: time them before and after.

## GLSL functions you'll meet

| Function | What it does |
|---|---|
| `mix(a, b, t)` | from a to b as t goes from 0 to 1 |
| `smoothstep(a, b, x)` | 0 below a, 1 above b, a smooth ramp between |
| `step(a, x)` | 0 below a, 1 above |
| `clamp(x, a, b)` | x, kept between a and b |
| `fract(x)` | the part after the decimal point |
| `dot(a, b)` | for directions, the cosine of the angle between them |
| `normalize(v)` | the same direction with length 1 |
| `length(v)` | how long it is |
| `texture(t, uv)` | the colour of a picture at `uv`, each 0 to 1 |
| `fwidth(x)` | how much x changes from this pixel to the next, for smooth edges |
| `discard` | leave this pixel alone |

GLSL wants a decimal point in every number: `2.0`, not `2`.
