# Payment Routing with Spring Boot and Deep Netts

This repository contains two Spring Boot examples that use a Deep Netts neural network to choose a payment processor
for a card transaction. Both examples train on synthetic data, run locally and need no external services.

| Example                         | Purpose                                                                 |
|---------------------------------|-------------------------------------------------------------------------|
| [`minimal/`](minimal/README.md) | The smallest complete integration of Deep Netts in a Spring Boot application. |
| [`extended/`](extended/README.md) | A routing service that covers the complete machine learning lifecycle. |

Start with the minimal example; the extended example builds on the same ideas.

## Comparison

|                       | Minimal                                   | Extended                                                       |
|-----------------------|-------------------------------------------|----------------------------------------------------------------|
| Processors            | 3                                         | 5, with eligibility rules and availability                     |
| Model inputs          | 5 request fields                          | 29 features derived from 13 transaction fields                 |
| REST endpoints        | 1                                         | 5, plus Spring Boot Actuator                                   |
| Evaluation            | Two non-ML baselines and the ideal choice | Fee-based fallback, training labels and the revenue optimum    |
| Model lifecycle       | Train, evaluate, save, load               | Also monitoring and quality-gated manual and scheduled retraining |
| First start           | 11.5–17.5 s                               | 56–74 s                                                        |

First-start times include training and were measured on the reference machine (Windows 11, JDK 25.0.4). Later starts
load the saved model in a few seconds.

## Prerequisites

- JDK 25 (required by Deep Netts 4.x)
- Maven 3.9 or later

## Quick Start

Each example is an independent Maven project. Run it from its own directory:

```bash
cd minimal
mvn spring-boot:run
```

```bash
cd extended
mvn spring-boot:run
```

Both applications listen on port 8080, so run one at a time. Each README documents the API, and each example contains a
`requests.http` file with sample requests.

## Repository Layout

```text
.
├── minimal/      Minimal example: 3 processors, 5 inputs, one endpoint
├── extended/     Extended example: eligibility, monitoring, retraining
├── SKILL.md      Guidance for AI coding assistants that customize these examples
└── prompts/      Reusable prompts for common customization tasks
```

Trained models (`*.dnet`) and build output are not part of the repository. Each example trains its model on the first
start.

## Customizing the Examples

Each README has a Customization section. [`SKILL.md`](SKILL.md) summarizes the rules and procedures for changing the
examples safely, and [`prompts/`](prompts) contains ready-to-use prompts for an AI coding assistant:

- [Explain the example](prompts/explain-the-example.md)
- [Add a processor or feature](prompts/add-processor-or-feature.md)
- [Train on your own data](prompts/train-on-own-data.md)
- [Review a model change](prompts/review-a-model-change.md)

## Limitations

Both examples use synthetic data. All reported evaluation results are simulation results that demonstrate the
workflow; they are not estimates of real-world performance. See the Limitations section of each README.
