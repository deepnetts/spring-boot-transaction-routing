---
name: deep-netts-transaction-routing
description: Customize, extend or review the "Transaction Routing with Deep Netts" examples (Spring Boot and Deep Netts 4.x). Use when adding processors or model inputs, replacing the synthetic training data, tuning training, or checking that a change keeps the machine learning workflow correct in minimal/ or extended/.
---

# Transaction Routing with Deep Netts

This skill describes how to change the two examples in this repository without breaking the machine learning
workflow. Read the README of the example you are changing before you start.

## Repository map

| Concern                    | `minimal/` (package `com.example.routing.minimal`)  | `extended/` (package `com.example.routing`)                |
|----------------------------|-----------------------------------------------------|------------------------------------------------------------|
| Processors and fees        | `domain/Processor`                                  | `domain/Route`                                             |
| Request record             | `domain/Payment`                                    | `domain/Transaction`                                       |
| Synthetic data and labels  | `ml/PaymentSimulator`                               | `ml/TrainingDataGenerator`                                 |
| Preprocessing              | `ml/PaymentEncoder` (implements `ml/TensorEncoder`) | `ml/FeatureEncoder` (implements `ml/TensorEncoder`)        |
| Training and evaluation    | `ml/RoutingModel` (`train`, `evaluate`)             | `ml/RoutingModelTrainer`                                   |
| Saving, loading, retraining| `ml/RoutingModel` (`save`, `load`)                  | `ml/RoutingModelService`                                   |
| Configuration              | `application.properties`                            | `application.yml`, `config/ModelProperties`                |
| REST endpoint              | `web/RoutingController`                             | `web/RoutingController`                                    |
| Tests                      | `src/test/.../minimal/ml`, `.../minimal/web`        | `src/test/...`, small training settings in `TestModelProperties` |

## Rules

1. **The enum order is the output order.** The constants of `Processor` and `Route` map, in declaration order, to the
   network's output neurons. Reordering or inserting constants invalidates saved models.
2. **Preprocessing must match the network.** Every input must be encoded in the same position for training and
   inference, scaled to roughly −1 to 1.
   - Minimal: `PaymentEncoder.encodeToTensor` and `PaymentEncoder.FEATURE_NAMES` must agree; the network size and the
     column names in `train` are derived from `FEATURE_NAMES`, and `PaymentEncoderTest` checks the count.
   - Extended: `FeatureEncoder.encodeToTensor` and `featureNames` must agree; `encodeToTensor` throws if the counts differ.
3. **Keep evaluation data independent.** Training data must never be generated with the evaluation seed or overlap
   the evaluation set. Do not tune thresholds or hyperparameters on the evaluation set and then report it as a held-out
   result.
4. **Delete the saved model after changing inputs or outputs.** The model file lives in `minimal/model/` or
   `extended/models/`.
   - The extended example retrains automatically if the number of inputs or outputs changed.
   - The minimal example does not check this.
5. **Keep the Deep Netts 4.0.5 workarounds:**
   - give the network the tensor from the encoder (`network.predict(tensor)`); never call Deep Netts
     `predict(float[])`, which fails on a network loaded from a file;
   - copy the scores that `predict` returns (`getValues().clone()`), because Deep Netts reuses the output array;
   - train on one thread (`DeepNetts.getInstance().setMaxThreads(1)`);
   - set `TabularDataSet.setColumnNames(...)` before training.
6. **Report results honestly.** Results on synthetic data are simulation results. Model scores are softmax outputs,
   not approval probabilities. Do not commit `*.dnet` files.

## Procedures

### Add a processor or route

1. Add the enum constant with its fees, and in the extended example its eligibility rules, at the end of `Processor` or
   `Route`.
2. Add its approval behavior: `PaymentSimulator.approvalProbability` or `TrainingDataGenerator.approvalRate`. Both
   are exhaustive `switch` expressions, so the compiler reports the missing case.
3. Update the tests that list processors or expected routes, and delete the saved model.

### Add a model input

1. Add the field, with validation, to `Payment` or `Transaction`.
2. Encode it in `PaymentEncoder.encodeToTensor` or `FeatureEncoder.encodeToTensor`, and add its name to
   `PaymentEncoder.FEATURE_NAMES` or `FeatureEncoder.featureNames`, in the same position.
3. Make the simulator use the field. An input that does not influence the labels carries no signal.
4. Update `requests.http`, the README request tables and the tests. Delete the saved model.

### Train on real data

1. Replace the simulator with a reader that returns `LabeledPayment` (minimal) or `LabeledTransaction` (extended)
   records.
2. Split the data once into training and evaluation sets, for example by time. Keep the evaluation set fixed so
   that models remain comparable and the extended quality gate stays meaningful.
3. Business-value metrics need approval estimates for every processor. Real logs only contain the outcome at the
   processor that was used, so labels and metrics derived from them are biased by past routing decisions. State this
   in the documentation.

### Tune training

- Minimal: change the constants in `RoutingModel.train`.
- Extended: change `routing.model.*` in `application.yml`.

Compare accuracy and net amount on the unchanged evaluation set before and after the change.

## Verification

Run these steps in the directory of the changed example:

1. `mvn test`
2. Delete the saved model, run `mvn spring-boot:run`, and check the evaluation table in the startup log.
3. Send the requests in `requests.http` and compare the routes with the README scenarios.
4. Restart and confirm that the log reports a loaded model and no training.
5. Update README numbers only with newly measured values.
