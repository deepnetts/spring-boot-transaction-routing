# Add a processor or feature

Use this prompt to extend an example. Replace the placeholders before sending it.

```text
Read SKILL.md and <example>/README.md, then make this change in <example>/:

<Describe the change, for example:
 - Add a processor PREMIUM_ACQUIRER with fee 2.0 % + 0.20 that approves travel payments well.
 - Add a model input "recurringCustomer" (boolean) that increases approval at all processors.>

Follow the matching procedure in SKILL.md and keep its rules, in particular the enum order, the
preprocessing consistency and the independent evaluation set.

Before changing code, list the files you will change. After the change:
1. Run `mvn test` and fix failures.
2. Delete the saved model, start the application and report the new evaluation table next to the
   previous one.
3. Update requests.http and the README sections that describe processors, inputs or results.
```
