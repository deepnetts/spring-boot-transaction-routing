# Review a model change

Use this prompt after changing features, processors, data or training settings.

```text
Read SKILL.md. Review the uncommitted changes in <example>/ against the rules in SKILL.md.

Check in particular:
1. Training and inference use the same preprocessing, and the feature and output counts agree.
2. The evaluation set is unchanged and independent of all training data.
3. The Deep Netts 4.0.4 workarounds are still in place.
4. Tests cover the change, and `mvn test` passes.
5. The evaluation results before and after the change, measured on the same evaluation set.
6. The README and requests.http match the new behavior, and every number in them was measured.

Report findings ordered by severity, with file and line. Do not modify files unless I ask.
```
