# JVM Debate Engine V3.0

### Resource-Aware Adaptive Multi-Agent AI Orchestration

**Author: Sri Harsha Nunna**

A Java-based research framework for adaptive multi-agent
LLM inference under memory, token and deadline constraints.

## Core Features

- Resource-aware adaptive orchestration
- Multi-persona AI debate
- Variance-aware latency prediction
- Memory guardrails
- Token budgeting
- Deadline-aware execution
- Java Flight Recorder telemetry
- Experiment checkpoint and recovery
- Research dashboard and REST APIs
- Local AI inference through Ollama

## Architecture

User Question -> Memory Guardrail -> Proposer Agent
-> Adaptive Controller -> Optional Critic
-> Optional Synthesizer -> Final Answer

## Experimental Evaluation

- Model: Llama 3.2 1B
- Runtime: Java 25
- Environment: Google Colab CPU
- Datasets: GSM8K and TruthfulQA-MC1
- Unique questions: 150
- Total experimental records: 1300
- Strategies: 4
- Records per strategy: 325
- Deadline: 60 seconds

## Experimental Results

| Strategy | Accuracy | Mean Latency | Within 60s | Timely Accuracy |
|---|---:|---:|---:|---:|
| ADAPTIVE_DEBATE | 34.15% | 28.70s | 97.85% | 33.23% |
| FIXED_DEBATE | 36.92% | 44.89s | 63.08% | 24.00% |
| SINGLE_AGENT | 29.23% | 15.51s | 99.69% | 29.23% |
| STATIC_THRESHOLD | 36.31% | 38.63s | 90.15% | 33.54% |


## Key Findings

- 36.05% lower mean latency compared with Fixed Debate.
- 4.92 percentage points higher accuracy than Single Agent.
- 9.23 percentage points higher timely accuracy than Fixed Debate.
- 97.85% of adaptive runs completed within 60 seconds.
- Adaptive Debate did not achieve the highest raw accuracy.
- Accuracy equivalence with Fixed Debate was not established.

## Research Visualizations

### Accuracy

![Accuracy](research-results/accuracy.png)

### Mean Latency

![Latency](research-results/latency.png)

### Deadline Performance

![Deadline](research-results/deadline.png)

### Timely Accuracy

![Timely Accuracy](research-results/timely-accuracy.png)

### P95 Latency

![P95 Latency](research-results/p95-latency.png)

## Getting Started

Requirements: Java 25, Maven and Ollama.

Run the following commands:

    ollama pull llama3.2:1b
    mvn clean test
    mvn exec:java -Dexec.mainClass=io.jvmdebate.DebateHttpServer

Open http://127.0.0.1:8080

## Research Verification

- 1300 unique experimental records verified.
- Zero duplicate experimental keys.
- Balanced strategy distribution.
- 670 recovery checkpoints audited.
- Zero detected agent sequence violations.
- Maven unit tests passed.
- Sampled JFR recording verified.

## Research Limitations

- Experiment target revised from 1800 to 1500 and then 1300.
- Two complete repetitions and 25 third-repetition questions.
- 510 basic records recovered from notebook logs.
- Approximate predictor state reconstruction.
- Runtime interruptions and model reloads may affect latency.
- Conservative Linux free-memory measurement.
- Container resource measurement warnings.
- Partial responses, timeouts and incorrect answers retained.
- Exploratory confidence intervals without multiplicity adjustment.
- Heuristic quality-gain estimation.
- Results limited to the evaluated model and environment.
- Full live API verification is separate from trace verification.

## Future Work

- Virtual Threads integration in V5.0
- Concurrent inference benchmarking
- Platform versus Virtual Thread evaluation
- Improved resource measurement
- Learned quality-gain prediction
- Larger language model evaluation

## Project Status

V3.0 Research Prototype.

An experimental research framework, not a production-certified system.
