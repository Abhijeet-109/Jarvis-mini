import os, platform, shutil, subprocess, sys

print("Python:", sys.version)
print("Platform:", platform.platform())
print("CPU cores:", os.cpu_count())
print(subprocess.run(["free", "-h"], capture_output=True, text=True).stdout)
total, used, free = shutil.disk_usage("/kaggle/working")
print(f"Working disk: {free/(1024**3):.1f} GB free / {total/(1024**3):.1f} GB total")
for pkg in ["torch", "transformers", "safetensors", "numpy", "protobuf", "sentencepiece", "huggingface_hub", "litert_torch", "litert_lm"]:
    try:
        m = __import__(pkg)
        print(f"  {pkg}: {getattr(m, '__version__', 'installed')}")
    except Exception as e:
        print(f"  {pkg}: NOT INSTALLED")
