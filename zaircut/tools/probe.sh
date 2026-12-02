#!/usr/bin/env bash
# Sondeo 3: orden de composición y efectos de composición en Media3.
set -u
M=https://dl.google.com/dl/android/maven2
V=1.11.1
W=$(mktemp -d); cd "$W"
for art in media3-transformer media3-effect media3-common media3-exoplayer; do
  curl -s -o $art.aar "$M/androidx/media3/$art/$V/$art-$V.aar" && mkdir -p $art && (cd $art && unzip -q -o ../$art.aar classes.jar)
done
CP=$(ls */classes.jar | tr '\n' ':')
echo "=== DefaultVideoCompositor full bytecode (filtered) ==="
javap -c -p -cp "$CP" androidx.media3.effect.DefaultVideoCompositor | grep -E 'private|public|protected|iinc|Method|Field|if_|goto|ldc' | cut -c1-200 | head -400
echo "=== effect classes list ==="
unzip -l media3-effect/classes.jar | awk '{print $4}' | grep '\.class$' | sed 's/\.class//' | tr '\n' ' '
echo
echo "=== Composition effects usage in CompositionPlayer ==="
javap -c -p -cp "$CP" androidx.media3.transformer.CompositionPlayer | grep -nE 'Composition.effects|videoEffects|getEffects|Field androidx/media3/transformer/Composition\.' | head -40
echo "=== EditedMediaItem/Effects speed ==="
javap -c -p -cp "$CP" androidx.media3.transformer.EditedMediaItem | grep -E 'String|Method' | cut -c1-220 | head -60
echo "=== GlUtil constants ==="
javap -constants -public -cp "$CP" androidx.media3.common.util.GlUtil | grep -E 'static final' 
echo "=== VideoFrameProcessor / DebugTraceUtil not needed; check SimpleBasePlayer surface methods ==="
javap -public -cp "$CP" androidx.media3.common.SimpleBasePlayer | grep -iE 'surface|texture' 
echo "=== audio: AudioMixer factory & DefaultAudioMixer ==="
javap -public -cp "$CP" 'androidx.media3.transformer.DefaultAudioMixer$Factory' 'androidx.media3.transformer.AudioMixer$Factory' 2>&1 | head -20
echo "=== ExperimentalFrameExtractor ==="
javap -public -cp "$CP" androidx.media3.transformer.ExperimentalFrameExtractor 'androidx.media3.transformer.ExperimentalFrameExtractor$Frame' 'androidx.media3.transformer.ExperimentalFrameExtractor$Configuration$Builder' 2>&1 | head -60
echo "=== Thumbnail strip ==="
unzip -l media3-effect/classes.jar media3-transformer/classes.jar | grep -i thumb
