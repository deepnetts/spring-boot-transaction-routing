# Payment Routing with Spring Boot and Deep Netts: Extended Example

This is the extended transaction routing example. A Spring Boot service routes card authorizations to one of five
payment processors. Hard business rules decide which processors can take a transaction, and a Deep Netts neural
network ranks the remaining ones. The example covers the complete machine learning lifecycle in one application:
synthetic training data, preprocessing, training, evaluation, saving, loading, inference, monitoring and quality-gated
retraining.

For the smallest possible starting point, see the [minimal example](../minimal/README.md).

## Prerequisites

- JDK 25 (required by Deep Netts 4.x)
- Maven 3.9 or later

## Quick Start

1. Start the application:

   ```bash
   cd extended
   mvn spring-boot:run
   ```

   On the first start, the application trains the network and saves it to `models/routing-model.dnet`. This took
   about 70 seconds on the reference machine (see [Evaluation](#evaluation)). Later starts load the saved model in a
   few seconds.

2. Request a routing decision:

   ```bash
   curl -H "Content-Type: application/json" \
        -d '{"transactionId": "demo-1", "amount": 120.00, "currency": "USD", "cardBrand": "VISA",
             "cardType": "CREDIT", "issuerCountry": "US", "merchantCountry": "US", "mcc": "5411",
             "channel": "ECOMMERCE", "threeDsAuthenticated": true, "customerRiskScore": 0.05,
             "timestamp": "2026-11-03T12:00:00Z"}' \
        http://localhost:8080/api/routing/decisions
   ```

   In Windows PowerShell:

   ```powershell
   Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/routing/decisions `
     -ContentType "application/json" `
     -Body '{"transactionId": "demo-1", "amount": 120.00, "currency": "USD", "cardBrand": "VISA", "cardType": "CREDIT", "issuerCountry": "US", "merchantCountry": "US", "mcc": "5411", "channel": "ECOMMERCE", "threeDsAuthenticated": true, "customerRiskScore": 0.05, "timestamp": "2026-11-03T12:00:00Z"}'
   ```

[`requests.http`](requests.http) contains requests for every endpoint and several demo scenarios. It can be run from
IntelliJ IDEA or VS Code, or used as a reference for Postman.

To retrain from scratch, stop the application, delete `models/routing-model.dnet` and start it again.

## How Routing Works

Each decision is made in two stages:

1. **Eligibility and availability.** Hard rules remove the routes that cannot process the transaction: unsupported
   card brand, card type or currency; cross-border transactions on a domestic-only route; amounts above the route
   limit. Routes marked unavailable are removed as well. If no route remains, the request fails with
   `422 Unprocessable Content`.
2. **Ranking.** The network scores all five routes. The scores of the eligible routes are rescaled to sum to 1, and
   the routes are ranked by score. If no model is loaded, eligible routes are ranked by estimated fee instead
   (`source: RULES_FALLBACK`).

The response lists every eligible route as a ranked candidate and every excluded route with its reason. A caller can
retry down the candidate list after a soft decline.

| Route                | Card brands                 | Card types | Currencies    | Domestic only | Max amount | Fee           |
|----------------------|-----------------------------|------------|---------------|---------------|-----------:|---------------|
| `DOMESTIC_ACQUIRER`  | Visa, Mastercard, Discover  | all        | USD, EUR, GBP | yes           |     50,000 | 1.50 % + 0.10 |
| `GLOBAL_ACQUIRER`    | all                         | all        | all           | no            |    100,000 | 2.90 % + 0.30 |
| `AMEX_DIRECT`        | Amex                        | all        | all           | no            |    100,000 | 2.50 % + 0.15 |
| `HIGH_RISK_ACQUIRER` | Visa, Mastercard            | all        | all           | no            |     10,000 | 4.50 % + 0.35 |
| `DEBIT_NETWORK`      | Visa, Mastercard, Discover  | debit      | USD           | yes           |     10,000 | 0.50 % + 0.22 |

A transaction is cross-border when the issuer country differs from the merchant country. Route definitions are in
[`Route`](src/main/java/com/example/routing/domain/Route.java). Availability is held in memory and resets when the
application restarts.

## API Reference

All endpoints are under `http://localhost:8080`. Errors use the RFC 9457 problem details format.

### `POST /api/routing/decisions`

Returns the ranked routes for a transaction.

**Request body**

| Field                  | Type    | Required | Description                                                       |
|------------------------|---------|----------|-------------------------------------------------------------------|
| `transactionId`        | string  | no       | Caller reference, returned in the response.                       |
| `amount`               | number  | yes      | Amount in major units of `currency`; must be positive.           |
| `currency`             | string  | yes      | ISO 4217 code, three uppercase letters.                           |
| `cardBrand`            | string  | yes      | `VISA`, `MASTERCARD`, `AMEX` or `DISCOVER`.                       |
| `cardType`             | string  | yes      | `CREDIT`, `DEBIT` or `PREPAID`.                                   |
| `issuerCountry`        | string  | yes      | ISO 3166 alpha-2 code of the issuing bank.                        |
| `merchantCountry`      | string  | yes      | ISO 3166 alpha-2 code of the merchant.                            |
| `mcc`                  | string  | yes      | Four-digit merchant category code.                                |
| `channel`              | string  | yes      | `ECOMMERCE`, `POS`, `RECURRING` or `MOTO`.                        |
| `threeDsAuthenticated` | boolean | no       | The cardholder passed 3-D Secure. Default `false`.                |
| `networkToken`         | boolean | no       | A network token is used instead of the card number. Default `false`. |
| `customerRiskScore`    | number  | no       | Fraud score from 0 (safe) to 1 (risky). Default `0`.              |
| `recentDeclines`       | integer | no       | Declines for this card in the last 24 hours. Default `0`.         |
| `timestamp`            | string  | no       | ISO 8601 date-time. Default: the current time.                    |

The time of day and the day of the week are model inputs. Set `timestamp` to get reproducible decisions.

**Response** for the Quick Start request:

```json
{
  "transactionId": "demo-1",
  "route": "DOMESTIC_ACQUIRER",
  "confidence": 1.0,
  "source": "MODEL",
  "modelVersion": "routing-1daef3c8-b62c-3e40-b375-e7ae23c76eab",
  "candidates": [
    { "route": "DOMESTIC_ACQUIRER", "score": 1.0, "estimatedFee": 1.90 },
    { "route": "GLOBAL_ACQUIRER", "score": 0.0, "estimatedFee": 3.78 },
    { "route": "HIGH_RISK_ACQUIRER", "score": 0.0, "estimatedFee": 5.75 }
  ],
  "excluded": [
    { "route": "AMEX_DIRECT", "reason": "card brand VISA not supported" },
    { "route": "DEBIT_NETWORK", "reason": "card type CREDIT not supported" }
  ]
}
```

The `modelVersion` value is illustrative. Each newly trained model receives a random version of the form
`routing-<UUID>`.

| Field          | Description                                                                                          |
|----------------|------------------------------------------------------------------------------------------------------|
| `route`        | Recommended route, the first candidate.                                                              |
| `confidence`   | Score of the recommended route. Not a calibrated probability.                                        |
| `source`       | `MODEL`, or `RULES_FALLBACK` when no model is loaded.                                                |
| `modelVersion` | Version of the model used, or `null` for the fallback.                                               |
| `candidates`   | Eligible routes ranked best first, with the rescaled model score and the estimated fee.              |
| `excluded`     | Routes that cannot take the transaction, with the reason.                                            |

**Errors**

| Status                     | Cause                                                                     |
|----------------------------|---------------------------------------------------------------------------|
| `400 Bad Request`          | A required field is missing or a value does not match its constraints. The `errors` property names each invalid field, for example `"currency: must match \"[A-Z]{3}\""`. |
| `422 Unprocessable Content`| No route can process the transaction. The `excluded` property lists the reasons. |

### `GET /api/routing/routes`

Lists all routes with their eligibility rules, fees and current availability.

### `PUT /api/routing/routes/{route}/availability`

Marks a route as available or unavailable, for example during a processor outage. Returns the updated route.

```json
{ "available": false }
```

### `GET /api/routing/model`

Returns the active model: version, origin (`TRAINED` or `LOADED`), creation time, feature and output names, and its
evaluation metrics, including the business-value comparison described in [Evaluation](#evaluation). Returns
`503 Service Unavailable` if no model is loaded.

### `POST /api/routing/model/retrain`

Trains a candidate model and activates it if it passes the quality gate. On success, returns the new model in the
same format as `GET /api/routing/model`.

If the candidate fails the quality gate, the endpoint returns `409 Conflict`. The active model stays in use, the saved
model file is not changed, and the `detail` property of the problem response contains the reason.

The request blocks until training is complete, which took 45–67 seconds on the reference machine.

## How It Works

The machine learning code is in the `ml` package:

| Step              | Class                   | Description                                                                 |
|-------------------|-------------------------|-----------------------------------------------------------------------------|
| Training data     | `TrainingDataGenerator` | Generates synthetic labelled transactions.                                  |
| Preprocessing     | `FeatureEncoder`        | Converts a transaction into a `Tensor1D` of 29 numbers, each roughly between −1 and 1. Implements the generic `TensorEncoder` interface. |
| Training          | `RoutingModelTrainer`   | Builds and trains the network.                                              |
| Evaluation        | `RoutingModelTrainer`   | Measures accuracy and business value on a fixed evaluation set.             |
| Saving / loading  | `RoutingModelService`   | Writes and reads the network with Deep Netts `FileIO`.                      |
| Inference         | `TrainedModel`          | Scores a transaction; called by `RoutingService`.                           |

**Preprocessing.** The 29 features are:
- the amount on a logarithmic scale;
- one-hot encodings of card brand, card type, channel, currency (USD, EUR, GBP, other) and merchant category
  (derived from the MCC);
- flags for cross-border, 3-D Secure and network token;
- the hour of day as sine and cosine;
- a weekend flag;
- the customer risk score and the number of recent declines.

Training and inference use the same encoder instance, `TrainedModel.ENCODER`, through the `TensorEncoder` interface.

**Training.** The network has the layers 29 → 32 → 16 (ReLU) → 5 (softmax), one output per route. It is trained with
cross-entropy loss and the Adam optimizer (learning rate 0.001, 20 epochs) on 20,000 synthetic transactions. The
weights are updated after every training example (see [Deep Netts 4.0.5 Notes](#deep-netts-405-notes)).

**Saving and loading.** Models are written to a temporary file and then moved into place, so an interrupted save never
leaves a partial model behind. On startup, the saved model is loaded if its number of inputs and outputs matches the
current code. Otherwise a new model is trained. The model version is stored in the model file.

Project layout:

```text
src/main/java/com/example/routing/
├── RoutingApplication.java          Spring Boot entry point
├── config/ModelProperties.java      routing.model.* configuration
├── domain/                          Transaction, Route and enums
├── ml/                              Training data, features, training, evaluation, model lifecycle, health
├── service/                         Two-stage routing, route availability
└── web/                             REST controller and error handling
```

Recommended reading order:
1. `Transaction` and `Route`
2. `RoutingService`
3. `TensorEncoder` and `FeatureEncoder`
4. `RoutingModelTrainer`
5. `RoutingModelService`
6. `RoutingController`

## Training Data

The example has no real authorization history. `TrainingDataGenerator` generates it:

- **Transactions:** random transactions with realistic attributes, for example log-normal amounts, six currencies and
  common MCCs.
- **Approval rates:** a hidden simulation gives each route a synthetic approval rate per transaction. It depends on,
  for example, the merchant category, the risk score, the channel and cross-border status.
- **Labels:** each transaction is labelled with the eligible route that maximizes
  `approval rate − 2 × fee rate`, plus a small random noise term.
- **Evaluation set:** 4,000 transactions generated with a separate fixed seed. Training data never uses that seed.

The network receives only the 29 features and the label. The approval rates are used only to create the labels and to
measure business value.

## Evaluation

Every model is evaluated on the same fixed evaluation set, and the result is logged and returned by
`GET /api/routing/model`. The results below are from a first start with the default configuration. They are
**simulation results on synthetic data**, not estimates of real-world performance.

| Strategy           | Average approval | Fees paid | Net amount | Share of gap closed |
|--------------------|-----------------:|----------:|-----------:|--------------------:|
| Fee-based fallback |          74.76 % |  6,321.60 | 309,268.72 |                 0 % |
| Deep Netts model   |          79.35 % |  9,434.26 | 327,259.22 |              98.0 % |
| Training labels    |          79.32 % |  9,353.84 | 327,088.94 |                   – |
| Revenue optimum    |          79.75 % | 10,042.32 | 327,631.40 |               100 % |

Model accuracy against the training labels: 0.9553.

All strategies choose only among eligible routes and are measured on the same 4,000 transactions.

- **Fee-based fallback:** the cheapest eligible route, as used by the service when no model is loaded.
- **Deep Netts model:** the eligible route with the highest model score.
- **Training labels:** the label-generating rule, `approval rate − 2 × fee rate` plus noise. It optimizes a
  weighted utility, not the net amount, so it is not the revenue optimum.
- **Revenue optimum:** the eligible route with the highest expected net amount. It is an upper bound that can only be
  computed because the simulator knows its approval rates.

Amounts are expected values. A fee is only paid when the transaction is approved, and
*net amount = approved amount − fees paid*. The model's net amount is slightly higher than that of its own training
labels because the model does not learn the label noise.

On the reference machine (Windows 11, JDK 25.0.4):
- A first start took 74.3 s, of which training was 67.8 s.
- A start that loads the saved model took 4.4–8.4 s.

## Monitoring

The application exposes the Spring Boot Actuator endpoints `health`, `info` and `metrics`.

**Model status.** The `routingModel` component of `GET /actuator/health` shows:
- the active model's version, origin, creation time, accuracy and share of the gap closed;
- after a retraining, the outcome (`lastRetraining`) and its time (`lastRetrainingAt`).

The version below is illustrative.

```json
"routingModel": {
  "status": "UP",
  "details": {
    "version": "routing-1daef3c8-b62c-3e40-b375-e7ae23c76eab",
    "origin": "LOADED",
    "createdAt": "2026-11-03T12:31:37.358758200Z",
    "accuracy": 0.95525,
    "modelGainCaptured": 0.9797317777941024
  }
}
```

The status stays `UP` when no model is loaded, because decisions continue with the fee-based fallback. The details
then say so.

**Decision counter.** `routing.decisions` counts decisions, tagged by `route` and `source`:

```bash
curl http://localhost:8080/actuator/metrics/routing.decisions
curl "http://localhost:8080/actuator/metrics/routing.decisions?tag=route:DOMESTIC_ACQUIRER"
```

## Retraining

Manual retraining (`POST /api/routing/model/retrain`) and scheduled retraining both follow the same steps:

1. Generate fresh training data with a new random seed. The seed is logged, so a training run can be reproduced.
2. Train a candidate model and evaluate it on the fixed evaluation set.
3. Apply the quality gate. The candidate is activated only if its net amount is at most `quality-tolerance` below the
   active model's.
4. If the candidate passes, save it and switch to it without interrupting requests in progress. Otherwise keep the
   active model and leave the saved file unchanged.

After a retraining, `GET /api/routing/model` and the health endpoint report the new model. Its metrics differ slightly
from the tables in this README, which describe the first model trained with the default seed.

Scheduled retraining is disabled by default. To enable it, set a Spring cron expression in `application.yml` or as an
environment variable:

```yaml
routing:
  model:
    retrain-cron: "0 0 3 * * *"   # every day at 03:00
```

```bash
ROUTING_MODEL_RETRAIN_CRON="0 0 3 * * *" mvn spring-boot:run
```

## Configuration

All settings are under `routing.model` in [`application.yml`](src/main/resources/application.yml):

| Property             | Default                     | Description                                                       |
|----------------------|-----------------------------|-------------------------------------------------------------------|
| `path`               | `models/routing-model.dnet` | Location of the saved model.                                      |
| `retrain-on-startup` | `false`                     | Train a new model on startup even if a saved model exists.        |
| `training-samples`   | `20000`                     | Number of training transactions.                                  |
| `test-samples`       | `4000`                      | Size of the fixed evaluation set.                                 |
| `hidden-layers`      | `[32, 16]`                  | Neurons per hidden layer.                                         |
| `max-epochs`         | `20`                        | Maximum number of training epochs.                                |
| `max-error`          | `0.05`                      | Training stops early when the loss falls below this value.        |
| `learning-rate`      | `0.001`                     | Adam learning rate.                                               |
| `seed`               | `42`                        | Seed of the first training run and the network weights. The evaluation set uses `seed − 1`. |
| `retrain-cron`       | `-`                         | Cron expression for scheduled retraining; `-` disables it.        |
| `quality-tolerance`  | `0.01`                      | Allowed drop in net amount for a candidate, as a fraction (0.01 = 1 %). |

## Limitations

- **Synthetic data.** Labels come from a simulation with a few rules and little noise, which makes high accuracy easy
  to reach. Real authorization data is noisier, and approval rates change over time. One feature, `weekend`, has no
  effect in the simulation.
- **Selection bias.** A real authorization log records the outcome only at the route that was used. The outcomes at
  the other routes are unknown, so labels cannot be created as directly as in this example.
- **Mixed-currency amounts.** Business-value totals add up amounts in their original currencies without conversion.
  They are synthetic amount units, suitable for comparing strategies but not as money.
- **Simplified revenue model.** The full amount counts as value instead of profit margin. Declined transactions are
  not retried. Fees are charged only on approval.
- **Scores are not probabilities.** `confidence` and the candidate scores are softmax outputs rescaled over the
  eligible routes. They rank routes, they are often exactly 0 or 1, and they are not calibrated approval probabilities.
- **Simple baseline.** The comparison uses the fee-based fallback. A hand-written routing rule was not evaluated and
  may perform close to the model on this data.
- **Single instance.** Route availability is in memory, and the model file is local. The evaluation assumes all
  routes are available.

## Customization

A saved model whose number of inputs or outputs no longer matches the code is detected on startup and replaced by a
newly trained one. Delete `models/routing-model.dnet` after other changes to the features or training data.

- **Add or change a route:** edit `Route`. The order of the enum constants is the order of the network's outputs. A
  new route also needs a case in `TrainingDataGenerator.approvalRate`.
- **Add a feature:**
  1. Add the field to `Transaction`.
  2. Encode it in `FeatureEncoder.encodeToTensor`.
  3. Add its name in `FeatureEncoder.featureNames`, in the same position.
- **Use your own data:** replace `TrainingDataGenerator` with a reader that returns `LabeledTransaction` records from
  historical authorizations, and evaluate on a held-out part of the same data. See Limitations for selection bias.
- **Change the trade-off between approval and cost:** adjust `FEE_WEIGHT` in `TrainingDataGenerator`.
- **Tune training or retraining:** use the properties under [Configuration](#configuration).

## Testing

```bash
mvn test
```

The tests use a smaller training configuration and run in about 40 seconds. They cover:
- feature encoding;
- that labels are always eligible routes;
- that the evaluation set is separate from all training data;
- the business-value calculation;
- saving and reloading a model without retraining, with identical predictions;
- the quality gate, which keeps the active model and file when a candidate is rejected;
- fresh training data after a restart, and unique model versions;
- eligibility, availability and the fee-based fallback;
- the REST and Actuator endpoints.

## Deep Netts 4.0.5 Notes

The example uses Deep Netts 4.0.5. The issues below were found with 4.0.4 and checked again with 4.0.5. All of them
are still present except the last one.

- Deep Netts `FeedForwardNetwork.predict(float[])` throws a `NullPointerException` on a network loaded from a file;
  `predict(Tensor)` works. The example never calls `predict(float[])`: `FeatureEncoder` returns a `Tensor1D`, and
  `TrainedModel.predict` passes that tensor to the network. Keep it that way when you change the code.
- `predict` returns the same output array on every call, so the next prediction overwrites the previous scores.
  `TrainedModel.predict` therefore returns a copy.
- Training uses one thread (`DeepNetts.getInstance().setMaxThreads(1)`, a JVM-wide setting). With the default
  multithreading, one epoch took 10.6–11.7 s on the reference machine with 4.0.4; with one thread it took 2.5–3.2 s.
  A shorter check with 4.0.5 showed a similar slowdown.
- `TabularDataSet.setColumnNames(...)` is required before training; the column names serve as class labels.
- The trainer updates the weights after every training example, also when batch mode is enabled. `setBatchMode` and
  `setBatchSize` therefore have no effect, and the example has no batch size setting. With the default settings,
  training with and without batch size 64 gave identical predictions on the evaluation set. A separate check with
  batch sizes 32 and 2,000 gave the same result with both 4.0.4 and 4.0.5. This was checked with CPU training only,
  not with CUDA.
- Deep Netts logs its training progress, one line per epoch, through `java.util.logging`. The lines go to standard
  error, so some IDEs show them in red; they are not errors. To hide them, set `logging.level.deepnetts` to `WARN`
  in `application.yml`.
- Fixed in 4.0.5: with 4.0.4, a network with a single sigmoid output failed with a `NullPointerException` after it
  was loaded from a file. This example does not use a sigmoid output.
