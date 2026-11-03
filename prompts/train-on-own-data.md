# Train on your own data

Use this prompt to replace the synthetic data with historical transactions. Replace the placeholders before sending it.

```text
Read SKILL.md and <example>/README.md. I want to train the <example> model on historical data instead of
the simulator.

Data: <file path and format, for example a CSV file with one row per transaction>
Columns: <list the columns and their meaning, including the processor used and the outcome>

1. Propose how to map the columns to the request record and how to derive a training label. Explain
   the selection bias: the data only shows the outcome at the processor that was actually used.
2. Propose a fixed split into training and evaluation data, for example by date.
3. After I approve, implement a reader that returns the labelled records. Keep the simulator for the
   tests. Do not use the evaluation data for training or tuning.
4. Report which business-value metrics are still meaningful with this data and which are not.

Do not present results as real-world performance unless they are measured on held-out real data.
```
