"""Generate Android notices from the exact crates used for the native build."""
import json
from pathlib import Path
import subprocess

metadata = subprocess.check_output(["cargo", "metadata", "--locked", "--format-version", "1",
                                    "--filter-platform", "aarch64-linux-android"])
packages = json.loads(metadata)["packages"]
roots = {p["name"]: Path(p["manifest_path"]).parent for p in packages}
text = []
for p in packages:
    if not p["source"]:
        continue
    base = Path(p["manifest_path"]).parent
    if p["name"] == "jni-sys-macros":
        base = roots["jni-sys"]
    license_file = next((base / name for name in ("LICENSE-MIT", "LICENSE-MIT.txt", "LICENSE-MIT.md", "LICENSE", "COPYRIGHT-RUST.txt") if (base / name).is_file()), None)
    if not license_file:
        raise ValueError(base)
    text.append(f'{p["name"]} {p["version"]} — {p["license"]}\n{p["repository"]}\n{", ".join(p["authors"])}\n\n{license_file.read_text()}')
out = Path("../../app/src/main/assets/diarypin-notices.txt")
out.parent.mkdir(exist_ok=True, parents=True)
out.write_text("\n\n".join(text))
