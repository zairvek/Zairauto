#!/usr/bin/env bash
# Sondeo de entorno y APIs para ZairCut (se ejecuta en CI, donde Google Maven es accesible).
set -u
M=https://dl.google.com/dl/android/maven2
latest() { curl -s "$M/$1/maven-metadata.xml" | grep -oE '<version>[^<]+' | sed 's/<version>//' | grep -vE 'alpha|beta|rc|dev' | tail -${2:-3} | tr '\n' ' '; }
echo "=== VERSIONS ==="
for a in com/android/tools/build/gradle androidx/media3/media3-transformer androidx/compose/compose-bom \
  androidx/activity/activity-compose androidx/lifecycle/lifecycle-runtime-compose androidx/lifecycle/lifecycle-viewmodel-compose \
  androidx/navigation/navigation-compose androidx/camera/camera-camera2 androidx/camera/camera-video androidx/camera/camera-view \
  androidx/core/core-ktx androidx/work/work-runtime-ktx androidx/datastore/datastore-preferences androidx/documentfile/documentfile \
  androidx/exifinterface/exifinterface androidx/security/security-crypto androidx/test/runner androidx/test/rules androidx/test/ext/junit \
  androidx/test/uiautomator/uiautomator androidx/test/espresso/espresso-core androidx/compose/ui/ui-test-junit4 \
  com/google/mlkit/segmentation-selfie com/google/mlkit/face-detection com/google/mlkit/face-mesh-detection com/google/mlkit/translate \
  com/google/mlkit/language-id com/google/mlkit/object-detection com/google/android/gms/play-services-mlkit-subject-segmentation \
  com/google/ai/edge/litert/litert androidx/core/core-splashscreen androidx/appcompat/appcompat; do
  echo "$a: $(latest $a 4)"
done
echo "=== SDK ==="
echo "ANDROID_HOME=$ANDROID_HOME"
ls "$ANDROID_HOME/platforms" "$ANDROID_HOME/build-tools" "$ANDROID_HOME/ndk" 2>&1 | tr '\n' ' '; echo
ls "$ANDROID_HOME/system-images" 2>&1 | tr '\n' ' '; echo
ls -la /dev/kvm 2>&1; which ffmpeg ffprobe 2>&1; ffmpeg -version 2>&1 | head -1
echo "=== MEDIA3 API ==="
V=$(curl -s "$M/androidx/media3/media3-transformer/maven-metadata.xml" | grep -oE '<version>[^<]+' | sed 's/<version>//' | grep -vE 'alpha|beta|rc' | tail -1)
echo "media3 stable: $V"
W=$(mktemp -d); cd "$W"
for art in media3-transformer media3-effect media3-common media3-exoplayer media3-muxer media3-ui; do
  curl -s -o $art.aar "$M/androidx/media3/$art/$V/$art-$V.aar" && mkdir -p $art && (cd $art && unzip -q -o ../$art.aar classes.jar) && echo "got $art $(stat -c %s $art.aar)"
done
CP=$(ls */classes.jar | tr '\n' ':')
dump() { for c in "$@"; do echo "--- $c"; javap -public -cp "$CP" "$c" 2>&1 | grep -v '^Compiled from'; done; }
dump androidx.media3.transformer.Composition androidx.media3.transformer.Composition\$Builder \
  androidx.media3.transformer.EditedMediaItemSequence androidx.media3.transformer.EditedMediaItemSequence\$Builder \
  androidx.media3.transformer.EditedMediaItem androidx.media3.transformer.EditedMediaItem\$Builder \
  androidx.media3.transformer.Transformer androidx.media3.transformer.Transformer\$Builder androidx.media3.transformer.Transformer\$Listener \
  androidx.media3.transformer.CompositionPlayer androidx.media3.transformer.CompositionPlayer\$Builder \
  androidx.media3.transformer.Effects androidx.media3.transformer.ProgressHolder androidx.media3.transformer.ExportResult \
  androidx.media3.transformer.ExportException androidx.media3.transformer.DefaultEncoderFactory androidx.media3.transformer.DefaultEncoderFactory\$Builder \
  androidx.media3.transformer.VideoEncoderSettings androidx.media3.transformer.VideoEncoderSettings\$Builder \
  androidx.media3.transformer.AudioMixer androidx.media3.transformer.InAppMp4Muxer androidx.media3.transformer.InAppFragmentedMp4Muxer \
  androidx.media3.common.VideoCompositorSettings androidx.media3.common.OverlaySettings \
  androidx.media3.effect.StaticOverlaySettings androidx.media3.effect.StaticOverlaySettings\$Builder \
  androidx.media3.effect.DefaultVideoCompositor androidx.media3.effect.GlEffect androidx.media3.effect.GlShaderProgram \
  androidx.media3.effect.BaseGlShaderProgram androidx.media3.effect.GlMatrixTransformation androidx.media3.effect.MatrixTransformation \
  androidx.media3.effect.Presentation androidx.media3.effect.Crop androidx.media3.effect.ScaleAndRotateTransformation\$Builder \
  androidx.media3.effect.OverlayEffect androidx.media3.effect.TextureOverlay androidx.media3.effect.BitmapOverlay androidx.media3.effect.TextOverlay \
  androidx.media3.effect.CanvasOverlay androidx.media3.effect.DrawableOverlay \
  androidx.media3.effect.RgbMatrix androidx.media3.effect.RgbAdjustment\$Builder androidx.media3.effect.HslAdjustment\$Builder \
  androidx.media3.effect.Contrast androidx.media3.effect.Brightness androidx.media3.effect.SingleColorLut androidx.media3.effect.ColorLut \
  androidx.media3.effect.GaussianBlur androidx.media3.effect.GaussianBlurWithFrameOverlaid androidx.media3.effect.FrameDropEffect \
  androidx.media3.effect.SpeedChangeEffect androidx.media3.effect.TimestampWrapper androidx.media3.effect.AlphaScale \
  androidx.media3.common.util.GlProgram androidx.media3.common.util.GlUtil androidx.media3.common.audio.AudioProcessor \
  androidx.media3.common.audio.BaseAudioProcessor androidx.media3.common.audio.SonicAudioProcessor androidx.media3.common.audio.SpeedProvider \
  androidx.media3.common.audio.ChannelMixingAudioProcessor androidx.media3.common.audio.ChannelMixingMatrix \
  androidx.media3.common.audio.SpeedChangingAudioProcessor androidx.media3.common.audio.AudioProcessor\$AudioFormat \
  androidx.media3.common.Effect androidx.media3.common.ColorInfo androidx.media3.common.MediaItem\$ClippingConfiguration\$Builder \
  androidx.media3.transformer.ExperimentalFrameExtractor androidx.media3.transformer.TransformationRequest\$Builder
echo "=== MEDIA3 CLASS LIST (transformer/effect) ==="
for art in media3-transformer media3-effect; do unzip -l $art/classes.jar | awk '{print $4}' | grep '\.class$' | grep -v '\$' | sed 's/\.class//' | tr '\n' ' '; echo; done
echo "=== MEDIA3 common.audio list ==="
unzip -l media3-common/classes.jar | awk '{print $4}' | grep 'common/audio/' | grep -v '\$' | tr '\n' ' '; echo
