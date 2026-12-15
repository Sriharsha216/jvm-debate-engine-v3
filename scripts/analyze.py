import sys
from pathlib import Path

import numpy as np
import pandas as pd
from scipy.stats import binomtest

if len(sys.argv) != 2:
    raise SystemExit(
        "Usage: py scripts/analyze.py <ieee-runs.csv>"
    )

path = Path(sys.argv[1])
df = pd.read_csv(path)

if df.empty:
    raise SystemExit("No experimental results")

for col in [
    "correct",
    "deadline_met",
    "correct_within_deadline"
]:
    df[col] = (
        df[col].astype(str).str.lower()
        .map({"true": 1, "false": 0})
    )

    if df[col].isna().any():
        raise ValueError(f"Invalid boolean column: {col}")

keys = [
    "dataset", "question_id",
    "repetition", "strategy"
]

if df.duplicated(keys).any():
    raise ValueError("Duplicate runs detected")

summary = df.groupby(
    ["dataset", "strategy"]
).agg(
    runs=("question_id", "count"),
    accuracy=("correct", "mean"),
    deadline_success=("deadline_met", "mean"),
    timely_accuracy=("correct_within_deadline", "mean"),
    mean_latency_ms=("elapsed_ms", "mean"),
    p50_ms=("elapsed_ms", "median"),
    p95_ms=("elapsed_ms", lambda x: np.quantile(x, .95)),
    p99_ms=("elapsed_ms", lambda x: np.quantile(x, .99)),
    mean_output_tokens=("output_tokens", "mean"),
    mean_calls=("completed_calls", "mean")
).reset_index()

summary.to_csv(
    path.parent / "strategy-summary.csv",
    index=False
)

rng = np.random.default_rng(42)

def bootstrap_ci(values, trials=10000):
    values = np.asarray(values, dtype=float)

    if len(values) == 0:
        return np.nan, np.nan

    means = np.array([
        rng.choice(
            values,
            size=len(values),
            replace=True
        ).mean()
        for _ in range(trials)
    ])

    return np.quantile(means, [.025, .975])

comparisons = []

for dataset, group in df.groupby("dataset"):

    # Aggregate repetitions by question.
    averaged = group.groupby(
        ["question_id", "strategy"]
    )["correct"].mean().unstack()

    first = group[
        group["repetition"] == 1
    ].pivot(
        index="question_id",
        columns="strategy",
        values="correct"
    )

    adaptive = "ADAPTIVE_DEBATE"

    for baseline in [
        "SINGLE_AGENT",
        "FIXED_DEBATE",
        "STATIC_THRESHOLD"
    ]:

        if not {adaptive, baseline}.issubset(
            averaged.columns
        ):
            continue

        paired = averaged[
            [adaptive, baseline]
        ].dropna()

        if paired.empty:
            continue

        differences = (
            paired[adaptive] - paired[baseline]
        )

        low, high = bootstrap_ci(differences)

        p = np.nan

        if {adaptive, baseline}.issubset(first.columns):

            pair = first[
                [adaptive, baseline]
            ].dropna()

            wins = int((
                (pair[adaptive] == 1)
                & (pair[baseline] == 0)
            ).sum())

            losses = int((
                (pair[adaptive] == 0)
                & (pair[baseline] == 1)
            ).sum())

            if not pair.empty:
                p = (
                    binomtest(
                        wins, wins + losses, .5
                    ).pvalue
                    if wins + losses else 1.0
                )

        comparisons.append({
            "dataset": dataset,
            "baseline": baseline,
            "paired_questions": len(paired),
            "accuracy_difference": differences.mean(),
            "bootstrap_ci_low": low,
            "bootstrap_ci_high": high,
            "mcnemar_p": p
        })

report = pd.DataFrame(comparisons)

if not report.empty:

    valid = report["mcnemar_p"].dropna()
    ordered = valid.sort_values()

    previous = 0.0
    count = len(ordered)

    for rank, (index, p) in enumerate(ordered.items()):
        adjusted = min(
            1.0,
            max(previous, (count - rank) * p)
        )

        report.loc[index, "holm_adjusted_p"] = adjusted
        previous = adjusted

report.to_csv(
    path.parent / "paired-comparisons.csv",
    index=False
)

print("\n=== STRATEGY SUMMARY ===")
print(summary.to_string(index=False))

print("\n=== PAIRED COMPARISONS ===")
print(report.to_string(index=False))

print("\nANALYSIS COMPLETE")
print("Verify experiment completeness before drawing conclusions.")