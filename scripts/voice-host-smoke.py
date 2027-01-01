"""Runs actual model weights on Linux; not a substitute for Android smoke testing."""
import pathlib
import sys
import time
import sherpa_onnx

models = pathlib.Path(sys.argv[1])
voice = models / "vits-piper-ar_JO-SA_miro_V2-high"
asr = models / "sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25"
for p in (voice / "ar_JO-SA_miro_V2-high.onnx", voice / "tokens.txt",
          voice / "espeak-ng-data" / "phondata", asr / "conv_frontend.onnx",
          asr / "encoder.int8.onnx", asr / "decoder.int8.onnx",
          asr / "tokenizer" / "vocab.json", asr / "tokenizer" / "merges.txt",
          asr / "tokenizer" / "tokenizer_config.json"):
    assert p.is_file() and p.stat().st_size > 0, p

config = sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(
    vits=sherpa_onnx.OfflineTtsVitsModelConfig(model=str(voice / "ar_JO-SA_miro_V2-high.onnx"),
        data_dir=str(voice / "espeak-ng-data"), tokens=str(voice / "tokens.txt")), num_threads=2))
assert config.validate()
tts = sherpa_onnx.OfflineTts(config)
text = "مرحباً، هذا اختبار للصوت العربي على الجهاز."
start = time.monotonic()
audio = tts.generate(text=text, sid=0, speed=1.0)
duration = len(audio.samples) / audio.sample_rate
assert 0.5 < duration < 30
print(f"Arabic voice generated {duration:.2f}s in {time.monotonic()-start:.2f}s", flush=True)
del tts
start = time.monotonic()
recognizer = sherpa_onnx.OfflineRecognizer.from_qwen3_asr(
    conv_frontend=str(asr / "conv_frontend.onnx"), encoder=str(asr / "encoder.int8.onnx"),
    decoder=str(asr / "decoder.int8.onnx"), tokenizer=str(asr / "tokenizer"),
    num_threads=3, sample_rate=16000, feature_dim=128, max_new_tokens=128)
stream = recognizer.create_stream()
stream.accept_waveform(audio.sample_rate, audio.samples)
recognizer.decode_stream(stream)
result = stream.result.text.strip()
assert result, "No text recognized"
print(f"Qwen3-ASR transcription: {result}", flush=True)
print(f"ASR initialization plus decode: {time.monotonic()-start:.2f}s", flush=True)
print("HOST SMOKE PASSED -- Android/device performance not measured", flush=True)
