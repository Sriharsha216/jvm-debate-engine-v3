from pathlib import Path
import json

import pandas as pd
import streamlit as st
import plotly.express as px

ROOT = Path(__file__).resolve().parent.parent
RESULTS = ROOT / "results"

st.set_page_config(
    page_title="JVM Debate Engine V3.0",
    page_icon="J",
    layout="wide"
)

st.title("JVM Debate Engine V3.0")
st.caption(
    "Resource-Aware Multi-Agent Orchestration | Research Console"
)

st.sidebar.title("Research Console")

page = st.sidebar.radio(
    "Navigation",
    [
        "Overview",
        "Strategy Comparison",
        "Latency Analysis",
        "Resource Monitoring",
        "Experiment Records",
        "Research Methodology"
    ]
)

files = sorted(
    RESULTS.glob("*/ieee-runs.csv"),
    key=lambda p: p.stat().st_mtime,
    reverse=True
)

if not files:
    st.info("No benchmark CSV results available.")
    st.write(
        "Run a live benchmark to populate this dashboard."
    )
    st.stop()

selected = st.sidebar.selectbox(
    "Experiment",
    files,
    format_func=lambda p: p.parent.name
)

manifest_path = selected.parent / "manifest.json"

manifest = (
    json.loads(manifest_path.read_text(encoding="utf-8"))
    if manifest_path.exists()
    else {}
)

df = pd.read_csv(selected)

if df.empty:
    st.warning("Experiment has no completed runs yet.")
    st.stop()

for column in [
    "correct",
    "deadline_met",
    "correct_within_deadline"
]:
    df[column] = (
        df[column].astype(str).str.lower()
        .map({"true": 1, "false": 0})
    )

    if df[column].isna().any():
        st.error(f"Invalid values in {column}")
        st.stop()

if df.duplicated(
    ["question_id", "strategy", "repetition"]
).any():
    st.error("Duplicate benchmark records detected.")
    st.stop()

strategies = st.sidebar.multiselect(
    "Strategies",
    df["strategy"].unique().tolist(),
    default=df["strategy"].unique().tolist()
)

df = df[df["strategy"].isin(strategies)].copy()

if df.empty:
    st.warning("Select at least one strategy.")
    st.stop()

st.sidebar.caption(
    "Displays recorded benchmark data. "
    "No simulated metrics are generated."
)

if st.sidebar.button("Refresh results"):
    st.rerun()

summary = df.groupby("strategy").agg(
    runs=("question_id", "count"),
    accuracy=("correct", "mean"),
    timely_accuracy=("correct_within_deadline", "mean"),
    deadline_success=("deadline_met", "mean"),
    latency_ms=("elapsed_ms", "mean"),
    output_tokens=("output_tokens", "mean")
).reset_index()

for c in [
    "accuracy", "timely_accuracy", "deadline_success"
]:
    summary[c] *= 100

if page == "Overview":

    st.subheader("Experiment Overview")

    a, b, c, d = st.columns(4)

    a.metric("Recorded Runs", len(df))
    b.metric("Questions", df["question_id"].nunique())
    c.metric("Accuracy", f'{df["correct"].mean()*100:.1f}%')
    d.metric("Mean Latency", f'{df["elapsed_ms"].mean()/1000:.2f}s')

    st.plotly_chart(
        px.bar(
            summary,
            x="strategy",
            y="runs",
            title="Recorded Runs by Strategy"
        ),
        use_container_width=True
    )

    st.dataframe(summary, use_container_width=True)

    st.subheader("Experiment Configuration")
    st.json(manifest)

elif page == "Strategy Comparison":

    st.subheader("Benchmark Strategy Comparison")

    st.plotly_chart(
        px.bar(
            summary,
            x="strategy",
            y=["accuracy", "timely_accuracy"],
            barmode="group",
            title="Accuracy and Accuracy Within Deadline"
        ),
        use_container_width=True
    )

    st.plotly_chart(
        px.bar(
            summary,
            x="strategy",
            y="deadline_success",
            title="Deadline Success (%)"
        ),
        use_container_width=True
    )

    st.plotly_chart(
        px.bar(
            summary,
            x="strategy",
            y="output_tokens",
            title="Mean Output Tokens"
        ),
        use_container_width=True
    )

elif page == "Latency Analysis":

    st.subheader("Latency Distribution")

    df["elapsed_seconds"] = df["elapsed_ms"] / 1000

    st.plotly_chart(
        px.box(
            df,
            x="strategy",
            y="elapsed_seconds",
            points="all",
            title="End-to-End Latency"
        ),
        use_container_width=True
    )

    percentiles = df.groupby("strategy")[
        "elapsed_ms"
    ].quantile([0.50, 0.95, 0.99]).unstack()

    percentiles.columns = ["P50", "P95", "P99"]

    st.dataframe(
        percentiles.round(2),
        use_container_width=True
    )

elif page == "Resource Monitoring":

    st.subheader("Recorded Resource Telemetry")

    df["RAM Before (MiB)"] = (
        df["available_ram_before_bytes"] / 1048576
    )

    df["RAM After (MiB)"] = (
        df["available_ram_after_bytes"] / 1048576
    )

    st.plotly_chart(
        px.box(
            df,
            x="strategy",
            y=["RAM Before (MiB)", "RAM After (MiB)"],
            title="Available Host Memory"
        ),
        use_container_width=True
    )

    st.plotly_chart(
        px.box(
            df,
            x="strategy",
            y="gc_pause_ms",
            title="JVM Garbage Collection Pause"
        ),
        use_container_width=True
    )

    st.caption(
        "JVM GC telemetry does not measure "
        "Ollama process memory or garbage collection."
    )

elif page == "Experiment Records":

    st.subheader("Raw Benchmark Records")

    st.dataframe(df, use_container_width=True)

    st.download_button(
        "Export Filtered CSV",
        df.to_csv(index=False),
        "benchmark-records.csv",
        "text/csv"
    )

    st.subheader("Recorded Stop Reasons")

    st.dataframe(
        df.groupby(
            ["strategy", "stop_reason"]
        ).size().reset_index(name="count"),
        use_container_width=True
    )

    st.write(
        "JFR recordings:",
        len(list(selected.parent.glob("*.jfr")))
    )

elif page == "Research Methodology":

    st.subheader("Experimental Methodology")

    st.markdown("""
    ### Benchmark strategies

    - Single Agent
    - Fixed Debate
    - Static Threshold
    - Adaptive Debate

    ### Evaluation metrics

    - Answer accuracy
    - Accuracy within deadline
    - End-to-end latency
    - Token consumption
    - JVM garbage collection pauses
    - Available host memory

    ### Research safeguards

    - Separate calibration, pilot and test datasets
    - Recorded experiment configuration
    - Checkpoint-based recovery
    - No fabricated experimental results

    ### Limitations

    - Partial experiments are not final evidence.
    - Quality estimation requires calibration.
    - Hardware conditions can influence latency.
    - Statistical significance must be evaluated separately.
    """)

st.divider()

st.caption(
    "JVM Debate Engine V3.0 | Experimental Research Platform"
)