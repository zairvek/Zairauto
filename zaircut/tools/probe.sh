#!/usr/bin/env bash
# Sondeo 2: comportamiento interno de Media3 relevante para ZairCut.
set -u
M=https://dl.google.com/dl/android/maven2
V=1.11.1
W=$(mktemp -d); cd "$W"
for art in media3-transformer media3-effect media3-common media3-exoplayer; do
  curl -s -o $art.aar "$M/androidx/media3/$art/$V/$art-$V.aar" && mkdir -p $art && (cd $art && unzip -q -o ../$art.aar classes.jar)
done
CP=$(ls */classes.jar | tr '\n' ':')
echo "=== CompositionPlayer strings ==="
javap -c -p -cp "$CP" androidx.media3.transformer.CompositionPlayer | grep -E 'ldc|String ' | grep -oE '// String .*' | sort -u | head -80
echo "=== CompositionPlayer methods ==="
javap -p -cp "$CP" androidx.media3.transformer.CompositionPlayer | head -120
echo "=== BitmapOverlay.getTextureId bytecode ==="
javap -c -p -cp "$CP" androidx.media3.effect.BitmapOverlay | sed -n '/getTextureId/,/^$/p' | head -60
echo "=== Transformer classes mentioning Gap/Blank ==="
unzip -l media3-transformer/classes.jar | awk '{print $4}' | grep -iE 'gap|blank|silent' 
echo "=== Strings in sequence/gap related classes ==="
for c in $(unzip -l media3-transformer/classes.jar | awk '{print $4}' | grep -iE 'gap|blank|SequenceAssetLoader|SequencePlayerHolder|CompositionPlayer' | sed 's/\.class$//; s#/#.#g'); do
  echo "--- $c"; javap -c -p -cp "$CP" "$c" 2>/dev/null | grep -oE '// String .*' | sort -u | head -30
done
echo "=== DefaultVideoCompositor strings ==="
javap -c -p -cp "$CP" androidx.media3.effect.DefaultVideoCompositor | grep -oE '// String .*' | sort -u | head -40
for c in androidx.media3.effect.DefaultVideoCompositor\$CompositorGlProgram; do javap -c -p -cp "$CP" "$c" 2>/dev/null | grep -oE '// String .*|glBlendFunc.*|Method android/opengl/GLES20.glBlend[^ ]*' | sort -u | head -40; done
echo "=== effect raw resources (shaders) ==="
unzip -l media3-effect.aar | grep -E 'res/raw|assets' | head -60
unzip -p media3-effect.aar 'res/raw/fragment_shader_compositor_glsl.glsl' 2>/dev/null | head -80
unzip -p media3-effect.aar 'assets/shaders/fragment_shader_compositor_es2.glsl' 2>/dev/null | head -80
echo "=== OverlayShaderProgram strings ==="
javap -c -p -cp "$CP" androidx.media3.effect.OverlayShaderProgram 2>/dev/null | grep -oE '// String .*|Method android/opengl/GLES20.gl[A-Za-z]*' | sort -u | head -40
echo "=== Base vertex shader used by custom programs ==="
unzip -l media3-effect.aar | grep -iE 'vertex' 
unzip -p media3-effect.aar 'assets/shaders/vertex_shader_transformation_es2.glsl' 2>/dev/null
echo "=== HardwareBuffer / FrameExtractor ==="
unzip -l media3-transformer/classes.jar | awk '{print $4}' | grep -iE 'FrameExtract|Thumbnail' 
javap -public -cp "$CP" androidx.media3.inspector.frame.FrameExtractor 2>&1 | head -5
