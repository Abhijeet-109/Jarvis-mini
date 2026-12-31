"""Run the exact 30-prompt stress test on a single Gemma 4 Ep2 LiteRT-LM model."""
import json
import os
import sys
from datetime import datetime

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from run_3model_stress_eval import BRAIN, SYS_PROMPT_PATH, eval_one_model

TARGETS = {
    "2xt4": {
        "tag": "gemma4_ep2_2xt4",
        "label": "gemma4_e2b Ep2 (2xT4 DDP, lr=5e-5)",
        "src": os.path.join(BRAIN, "gemma4_ep2_2xt4", "jarvis_v3_gemma4_ep2_2xt4.litertlm"),
        "size_label": "2.460 GiB",
        "out_json": os.path.join(BRAIN, "gemma4_ep2_2xt4", "stress_results.json"),
    },
    "normal": {
        "tag": "gemma4_ep2_normal",
        "label": "gemma4_e2b Ep2 (1xT4 Normal, lr=4e-5)",
        "src": os.path.join(BRAIN, "gemma4_ep2_normal", "jarvis_v3_gemma4_ep2_normal.litertlm"),
        "size_label": "2.460 GiB",
        "out_json": os.path.join(BRAIN, "gemma4_ep2_normal", "stress_results.json"),
    },
    "masked": {
        "tag": "gemma4_ep2_masked",
        "label": "gemma4_e2b Ep2 Masked (2xT4 DDP, lr=2e-5)",
        "src": os.path.join(BRAIN, "gemma4_ep2_masked", "jarvis_v3_gemma4_ep2_masked.litertlm"),
        "size_label": "2.460 GiB",
        "out_json": os.path.join(BRAIN, "gemma4_ep2_masked", "stress_results.json"),
    },
}


def main():
    if len(sys.argv) != 2 or sys.argv[1] not in TARGETS:
        raise SystemExit(f"Usage: {sys.argv[0]} [2xt4|normal|masked]")
    t = TARGETS[sys.argv[1]]
    if not os.path.isfile(t["src"]):
        raise FileNotFoundError(f"Missing model: {t['src']}")
    sys_prompt = open(SYS_PROMPT_PATH, encoding="utf-8").read().strip()
    generated_at = datetime.now().strftime("%Y-%m-%d %H:%M IST")
    res = eval_one_model(t, sys_prompt)
    payload = {"generated_at": generated_at, "model": res}
    with open(t["out_json"], "w", encoding="utf-8") as f:
        json.dump(payload, f, indent=2, ensure_ascii=False)
    s = res["summary"]
    print(
        f"\nDONE {t['label']} | Acc {s['overall_acc_pct']}% ({s['pass']}/30) | "
        f"Fmt {s['format_pct']}% | Avg {s['avg_ms']} ms | Med {s['median_ms']} ms | P95 {s['p95_ms']} ms",
        flush=True,
    )
    print(f"Saved: {t['out_json']}", flush=True)


if __name__ == "__main__":
    main()
