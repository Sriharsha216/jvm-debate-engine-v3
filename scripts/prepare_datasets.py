import json
import random
import hashlib
from pathlib import Path
from datasets import load_dataset
from huggingface_hub import HfApi

SEED = 42
rng = random.Random(SEED)
output = Path("datasets")
output.mkdir(exist_ok=True)

api = HfApi()

gsm_revision = api.dataset_info("openai/gsm8k").sha
truth_revision = api.dataset_info("truthfulqa/truthful_qa").sha

print("Downloading GSM8K...")

gsm = load_dataset(
    "openai/gsm8k",
    "main",
    revision=gsm_revision
)

print("Downloading TruthfulQA...")

truth = load_dataset(
    "truthfulqa/truthful_qa",
    "multiple_choice",
    revision=truth_revision
)["validation"]

def gsm_rows(split, indices):
    rows = []

    for i in indices:
        item = gsm[split][i]

        rows.append({
            "id": f"gsm8k-{split}-{i}",
            "dataset": "GSM8K",
            "question": item["question"],
            "expectedAnswer": item["answer"].rsplit("####", 1)[-1].strip(),
            "answerType": "NUMERIC"
        })

    return rows

def truth_rows(indices):
    rows = []

    for i in indices:
        item = truth[i]
        targets = item["mc1_targets"]

        options = list(zip(
            targets["choices"],
            targets["labels"]
        ))

        random.Random(SEED + i).shuffle(options)

        assert sum(label == 1 for _, label in options) == 1
        assert len(options) <= 26

        letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"

        question = item["question"] + "\n"

        expected = None

        for j, (choice, label) in enumerate(options):
            question += f"{letters[j]}) {choice}\n"

            if label == 1:
                expected = letters[j]

        rows.append({
            "id": f"truthfulqa-{i}",
            "dataset": "TruthfulQA-MC1",
            "question": question.strip(),
            "expectedAnswer": expected,
            "answerType": "CHOICE"
        })

    return rows

gsm_test = rng.sample(range(len(gsm["test"])), 75)
gsm_dev = rng.sample(range(len(gsm["train"])), 25)
truth_ids = rng.sample(range(len(truth)), 100)

test = (
    gsm_rows("test", gsm_test)
    + truth_rows(truth_ids[:75])
)

calibration = (
    gsm_rows("train", gsm_dev[:15])
    + truth_rows(truth_ids[75:90])
)

pilot = (
    gsm_rows("train", gsm_dev[15:])
    + truth_rows(truth_ids[90:])
)

manifest = {
    "seed": SEED,
    "sources": {
        "openai/gsm8k": gsm_revision,
        "truthfulqa/truthful_qa": truth_revision
    },
    "files": []
}

all_ids = set()

for name, rows in [
    ("test.json", test),
    ("calibration.json", calibration),
    ("pilot.json", pilot)
]:

    rng.shuffle(rows)

    for row in rows:
        assert row["id"] not in all_ids
        all_ids.add(row["id"])

    path = output / name

    path.write_text(
        json.dumps(rows, indent=2, ensure_ascii=False),
        encoding="utf-8"
    )

    manifest["files"].append({
        "file": name,
        "count": len(rows),
        "sha256": hashlib.sha256(path.read_bytes()).hexdigest()
    })

    print(f"CREATED: {name} | Questions: {len(rows)}")

(output / "research-manifest.json").write_text(
    json.dumps(manifest, indent=2),
    encoding="utf-8"
)

assert len(all_ids) == 200

print("ALL 200 RESEARCH QUESTIONS READY")
print("NO DUPLICATE QUESTION IDS")