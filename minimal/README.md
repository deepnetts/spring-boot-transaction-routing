# Payment Routing with Spring Boot and Deep Netts: Minimal Example

This example shows how to train a Deep Netts neural network inside a Spring Boot application and use it in a REST
endpoint. The application recommends one of three payment processors for a card payment. The network is trained on
synthetic data when the application first starts.

## Overview

A merchant can send each card payment to one of three processors. The processors charge different fees and approve
different kinds of payments at different rates. A declined payment is a lost sale, so the cheapest processor is not
always the best choice.

| Processor          | Fee                                       |
|--------------------|-------------------------------------------|
| `LOCAL_BANK`       | 1.0 % + €0.10 (debit cards: 0.3 % + €0.10) |
| `GLOBAL_PROCESSOR` | 2.5 % + €0.25                             |
| `RISK_SPECIALIST`  | 3.5 % + €0.30                             |

Fees are known in advance. Approval rates are not; they have to be learned from past payments. The network learns,
from five payment attributes, which processor maximizes the expected amount the merchant receives after fees.

## Prerequisites

- JDK 25 (required by Deep Netts 4.x)
- Maven 3.9 or later

## Quick Start

1. Start the application:

   ```bash
   cd minimal
   mvn spring-boot:run
   ```

   On the first start, the application trains the network, saves it to `model/routing-model.dnet` and logs an
   evaluation. Later starts load the saved model.

2. Request a recommendation:

   ```bash
   curl -H "Content-Type: application/json" \
        -d '{"amount": 120, "crossBorder": true, "online": true, "debitCard": false, "riskScore": 0.05}' \
        http://localhost:8080/api/routing/recommendation
   ```

   In Windows PowerShell:

   ```powershell
   Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/routing/recommendation `
     -ContentType "application/json" `
     -Body '{"amount": 120, "crossBorder": true, "online": true, "debitCard": false, "riskScore": 0.05}'
   ```

   Response:

   ```json
   {
     "processor": "GLOBAL_PROCESSOR",
     "modelScores": { "LOCAL_BANK": 0.0, "GLOBAL_PROCESSOR": 1.0, "RISK_SPECIALIST": 0.0 },
     "baselineProcessor": "LOCAL_BANK"
   }
   ```

More sample requests are in [`requests.http`](requests.http). It can be run from IntelliJ IDEA or VS Code, or used as a
reference for Postman.

To retrain the model, stop the application, delete the `model` directory and start the application again.

## API Reference

### `POST /api/routing/recommendation`

Returns the recommended processor for a payment.

**Request body**

| Field         | Type    | Constraints | Description                                        |
|---------------|---------|-------------|----------------------------------------------------|
| `amount`      | number  | > 0         | Payment amount in EUR.                             |
| `crossBorder` | boolean |             | The card was issued in another country.            |
| `online`      | boolean |             | Online purchase (`false` for in-store).            |
| `debitCard`   | boolean |             | Debit card (`false` for credit card).              |
| `riskScore`   | number  | 0 to 1      | Fraud score from the merchant's risk system.       |

**Response body**

| Field               | Type   | Description                                                            |
|---------------------|--------|------------------------------------------------------------------------|
| `processor`         | string | Processor with the highest model score.                                |
| `modelScores`       | object | Softmax output of the network, one score per processor, summing to 1.  |
| `baselineProcessor` | string | Processor chosen by the non-ML baseline (lowest fee).                  |

`modelScores` ranks the processors as candidates for the best choice. The scores are not approval probabilities and
are not calibrated confidence values.

**Errors**

| Status            | Cause                                                     |
|-------------------|-----------------------------------------------------------|
| `400 Bad Request` | `amount` is not positive, `riskScore` is outside 0 to 1, a field is missing, or the body is not valid JSON. |

Errors use the RFC 9457 problem details format. For invalid values, `errors` names each field:

```json
{
  "detail": "Invalid payment",
  "instance": "/api/routing/recommendation",
  "status": 400,
  "title": "Bad Request",
  "errors": ["amount: must be greater than 0", "riskScore: must be less than or equal to 1.0"]
}
```

**Example scenarios**

| Payment                                              | `processor`        |
|------------------------------------------------------|--------------------|
| €80, domestic, in store, debit card, risk 0.05       | `LOCAL_BANK`       |
| €120, card from abroad, online, credit card, risk 0.05 | `GLOBAL_PROCESSOR` |
| €60, domestic, online, credit card, risk 0.7         | `RISK_SPECIALIST`  |

## How It Works

The machine learning workflow is in
[`RoutingModel`](src/main/java/com/example/routing/minimal/ml/RoutingModel.java), with one method per step.
Preprocessing is done by [`PaymentEncoder`](src/main/java/com/example/routing/minimal/ml/PaymentEncoder.java), an
implementation of the generic [`TensorEncoder`](src/main/java/com/example/routing/minimal/ml/TensorEncoder.java)
interface that turns a business record into a Deep Netts tensor.

| Step                | Method                   | Description                                                         |
|---------------------|--------------------------|---------------------------------------------------------------------|
| 1. Preprocessing    | `PaymentEncoder.encodeToTensor` | Converts the five request fields to a `Tensor1D` with values from 0 to 1. The amount uses a logarithmic scale. |
| 2. Training         | `train`         | Feed-forward network 5 → 16 (ReLU) → 3 (softmax), cross-entropy loss, Adam optimizer, 100 epochs. |
| 3. Evaluation       | `evaluate`      | Compares the model with two non-ML baselines on held-out payments.           |
| 4. Saving / loading | `save` / `load` | Writes and reads the network with Deep Netts `FileIO`.                       |
| 5. Inference        | `recommend`     | Scores a payment for the REST endpoint.                                      |

On startup, `RoutingModel` loads the saved network if the file exists. Otherwise it trains and saves a new one.
In both cases it then logs an evaluation.

Project layout:

```text
src/main/java/com/example/routing/minimal/
├── MinimalRoutingApplication.java      Spring Boot entry point
├── domain/
│   ├── Payment.java                    Request record with validation
│   ├── RoutingRecommendation.java      Response record
│   └── Processor.java                  Processors, fees and the two baselines
├── ml/
│   ├── TensorEncoder.java              Generic interface: business record → Deep Netts tensor
│   ├── PaymentEncoder.java             Encodes a payment as the network's five inputs
│   ├── RoutingModel.java               Machine learning workflow
│   └── PaymentSimulator.java           Synthetic training and test data
└── web/
    └── RoutingController.java          REST endpoint and error responses
```

The packages separate three concerns: `domain` holds the business records and rules and knows nothing about machine
learning, `ml` holds everything that touches Deep Netts, and `web` holds the HTTP layer.

Recommended reading order:
1. `domain`: `Payment` and `RoutingRecommendation`, then `Processor`
2. `web`: `RoutingController`
3. `ml`: `TensorEncoder` and `PaymentEncoder`, then `RoutingModel`, then `PaymentSimulator`

## Training Data

The example has no real payment history. `PaymentSimulator` generates synthetic data:

- 5,000 training payments and 1,000 test payments, each set with its own fixed random seed.
- Each payment is labelled with the processor that has the highest expected revenue,
  `approval probability × (amount − fee)`. The approval probabilities are synthetic rules inside the simulator.
- The label distribution is `LOCAL_BANK` 47 %, `RISK_SPECIALIST` 33 % and `GLOBAL_PROCESSOR` 19 %.

The network receives only the five request fields and the label. The simulated approval probabilities are used only
to create the labels and to calculate the evaluation.

## Evaluation

The application logs this evaluation on startup. The results below are **from the synthetic test set**. They
demonstrate the workflow and are not estimates of real-world performance.

| Strategy           | Best processor chosen | Average approval | Fees paid (EUR) | Merchant keeps (EUR) | Gain captured |
|--------------------|----------------------:|-----------------:|----------------:|---------------------:|--------------:|
| Cheapest processor |                48.7 % |          74.74 % |          681.59 |            81,955.45 |         0.0 % |
| Simple rule        |                89.4 % |          84.44 % |        2,326.09 |            97,778.61 |        92.9 % |
| Deep Netts model   |                97.4 % |          84.55 % |        2,405.06 |            98,696.95 |        98.3 % |
| Best possible      |               100.0 % |          84.62 % |        2,450.26 |            98,986.02 |       100.0 % |

All strategies are evaluated on the same 1,000 test payments with the same fees and approval probabilities.

- **Cheapest processor:** always chooses the lowest fee, which is always `LOCAL_BANK`.
- **Simple rule:** a risk score above 0.25 goes to `RISK_SPECIALIST`; otherwise a card from abroad goes to
  `GLOBAL_PROCESSOR`; otherwise `LOCAL_BANK`.
- **Best possible:** uses the simulator's own labels. It is an upper bound, not an achievable strategy.

The amounts are expected values: a fee is only paid when the payment is approved, and
*merchant keeps = approved amount − fees paid*. *Gain captured* is the share of the difference between
"cheapest processor" and "best possible" that a strategy achieves. Because the seeds are fixed, every run gives the
same results.

On the reference machine (Windows 11, JDK 25.0.4):
- A first start took 11.5–17.5 s, of which training was 7.7–12.6 s.
- A start that loads the saved model took 3.4–7.8 s.

## Limitations

- **Noise-free labels.** Each label is computed exactly from the same five inputs the network receives. Real data
  contains noise and factors the model does not see.
- **Selection bias.** A real transaction log records one outcome per payment, approved or declined, and only for the
  processor that was used. The outcome at other processors is unknown, and past routing decisions bias the data.
- **Simplified revenue model.** The full amount counts as value instead of profit margin. Declined payments are not
  retried. Approval rates do not change over time.
- **Strong rule-based alternative.** On this data, a two-line rule achieves 92.9 % of the possible gain. Its 0.25
  threshold was picked by trying values on simulated payments. The example shows how a network learns a routing policy
  from labelled examples; it does not show that machine learning outperforms a tuned rule.

## Customization

Delete the `model` directory after any change to the inputs or processors, so that a new network is trained.

- **Change fees or processors:** edit `Processor`. The order of the enum constants is the order of the network's
  outputs. A new processor also needs an approval rule in `PaymentSimulator.approvalProbability`.
- **Change the inputs:**
  1. Add the field to `Payment`.
  2. Encode it in `PaymentEncoder.encodeToTensor`, scaled to roughly 0 to 1.
  3. Add its name to `PaymentEncoder.FEATURE_NAMES`, in the same position. The network size and the column names
     in `RoutingModel.train` follow from this list.
- **Use your own data:** replace `PaymentSimulator.generate` with code that returns `LabeledPayment` records built
  from historical payments. Take the selection bias described under Limitations into account.
- **Tune training:** the hidden layer size, learning rate and number of epochs are set in `RoutingModel.train`.

## Testing

```bash
mvn test
```

The tests check that:
- the encoder produces one value per feature name, in the documented order and scale;
- the labels and both baselines follow their rules;
- training and test data are separate;
- the model outperforms both baselines on the test set;
- the reported amounts match the revenue formula;
- a saved and reloaded model gives identical predictions;
- the REST endpoint returns the expected processor for the three example scenarios and rejects invalid input.

The test suite takes about 30–40 seconds.

## Deep Netts 4.0.5 Notes

The example uses Deep Netts 4.0.5. The issues below were found with 4.0.4 and checked again with 4.0.5. All of them
are still present except the last one.

- Deep Netts `FeedForwardNetwork.predict(float[])` throws a `NullPointerException` on a network loaded from a file;
  `predict(Tensor)` works. The example never calls `predict(float[])`: `PaymentEncoder` returns a `Tensor1D`, and
  `RoutingModel.predict` passes that tensor to the network. Keep it that way when you change the code.
- `predict` returns the same output array on every call, so the next prediction overwrites the previous scores.
  `RoutingModel.predict` therefore returns a copy.
- Training uses one thread (`DeepNetts.getInstance().setMaxThreads(1)`, a JVM-wide setting). For this small network,
  the default multithreading made each epoch about 25 times slower with 4.0.4; a shorter check with 4.0.5 showed a
  similar slowdown.
- `TabularDataSet.setColumnNames(...)` is required before training. Without it, training fails with
  `Class label cannot be null or empty String`.
- The trainer updates the weights after every training example, also when batch mode is enabled. With 5,000 payments
  and 100 epochs, that is 500,000 updates. `setBatchMode` and `setBatchSize` therefore have no effect, and the example
  does not set them. In a test with the same data and seed, training without batch mode and with batch sizes 32, 500
  and 2,000 gave identical losses and predictions, with both 4.0.4 and 4.0.5. This was checked with CPU training
  only, not with CUDA.
- Deep Netts logs its training progress, one line per epoch, through `java.util.logging`. The lines go to standard
  error, so some IDEs show them in red; they are not errors. To hide them, set `logging.level.deepnetts=WARN` in
  `application.properties`.
- Fixed in 4.0.5: with 4.0.4, a network with a single sigmoid output failed with a `NullPointerException` after it
  was loaded from a file. This example does not use a sigmoid output.
