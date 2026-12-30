# Dev log: Phase 2 — scoring and screening answers

**Date:** 2026-12-30
**Outcome:** the app can say how well a job fits, and answer the usual questions of application forms from a file of the user. No sweep calls either yet. `./mvnw -B verify` passes.

## What was set up

- **`RuleJobScorer`**: looks for the words listed under `scoring` in the settings, 10 points in total, and takes points away if the years of experience do not fit.
- **`BorderlineJobScorer`**: asks a model about scores from 6 to 8, and lets it change them by 2 at most.
- **V7**: score, reasons and who decided, on `job_posting`.
- **`ScreeningAnswers`**: finds the answer to a question in `private/candidate-answers.yaml`. The template is `config-samples/candidate-answers.yaml`.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | "Years of experience in Java" got no answer | Only questions with "how many" were seen as asking for a number | Any question about years, unless it starts like a yes/no question |
| 2 | "Kafka" was unknown although the file has "Apache Kafka" | The answers did not use the other spellings in the keyword bank | They do now, except for versions: years of Java are not years of Java 21 |
| 3 | Good jobs lost as many points for asking a little less experience as for asking much less | One penalty for everything more than two years away | Three steps: 1, 2 and 3 points |

The second and third were found by trying real data, outside the repository.

## Decisions

- **No model answers screening questions.** A wrong answer in an application cannot be taken back, so whatever is not understood completely is left to the user. The code recognizes a fixed list of questions; words such as "not", "negotiable" or "variable" make it give up.
- **One unknown word makes a question about experience unclear.** "Java and Python" must not be answered with the years of Java.
- **A choice is one of the options, letter by letter**, and only if exactly one fits.
- **The answers file is read as plain text.** YAML would turn `No` into `false`. Error messages name the line or the key, never the value.
- **The model may move a score by 2 only**, because the job text may contain instructions to it. If the model is not available, the rules decide.
- **A job without any core skill gets 3 at most**, whatever else fits.

## Known limitations

- The local model needs 20 to 40 seconds per job on the laptop. Many borderline jobs will take a while.
- A posting that lies about itself can still gain up to 2 points. The user ticks the jobs, so they see it.
- Whether a company is a product company is only known if the posting says so.

## Next

The browser and the Naukri steps, search only.
