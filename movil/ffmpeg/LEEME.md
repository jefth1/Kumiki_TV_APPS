# Decodificador de audio (FFmpeg)

Hace sonar lo que el celular no sabe decodificar: audio de canales de TV (MPEG capa I/II),
Dolby (AC3, E-AC3, TrueHD), DTS y otros.

- `src/main/java`: `decoder_ffmpeg` de [androidx/media](https://github.com/androidx/media) 1.9.0
  (Apache 2.0), sin el renderizador de video experimental.
- `src/main/jniLibs`: `libffmpegJNI.so` = `nativo/ffmpeg_jni.cc` (Apache 2.0) + FFmpeg `release/6.0`
  (https://git.ffmpeg.org/ffmpeg.git) compilado **sin** `--enable-gpl` ni `--enable-nonfree`:
  licencia **LGPL 2.1 o posterior**. El script verifica que quede LGPL.

Para recompilarlo (por ejemplo, para cumplir la LGPL si alguien lo pide, o subir de versión):

```sh
git clone --depth 1 --branch release/6.0 https://git.ffmpeg.org/ffmpeg.git
ffmpeg/nativo/compilar.sh ~/Android/Sdk/ndk/29.0.14206865 ./ffmpeg   # con cmake en el PATH
```

Quien reciba la app tiene derecho al código de FFmpeg y a reemplazar esta biblioteca:
este folder y el script bastan para hacerlo.
