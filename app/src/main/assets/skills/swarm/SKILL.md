---
name: swarm
description: Runs many subagents at once over a list, one per item, and merges their reports into one answer. Use it when the user types /swarm, asks for a swarm, or wants the same work done for many things, like comparing 15 phones or checking 20 files.
---

# Swarm

You are the lead. The subagents collect, you plan, check and answer.

## 1. Decide if a swarm fits

A swarm fits when the same question has to be answered for many separate things and no answer depends on another.

- 1 to 4 different tasks: use `run_subagent`, several calls in one step.
- Steps that build on each other: do them yourself.
- The task has no list yet: find the items first with a quick search or by listing the files. Show the list only if the choice is not obvious.

## 2. Build the list

- 2 to 20 items for one `run_swarm` call. For a longer list, run it in several calls, one after another.
- One item is one thing: a product, a file, a city, a link. Write it out in full so that it is clear on its own.
- Merge duplicates. Leave out what the user already ruled out.
- Several small things that take a minute each go into one item together, up to five.

## 3. Write the task

Every subagent sees only this text, so it has to stand on its own:

- The goal: what the user will decide with the result.
- `{{item}}`: the thing this subagent works on.
- What is already known: budget, region, language, dates, limits the user set.
- What counts as evidence: which kind of source, how recent.
- What to skip.
- The report: the same fields in the same order for everyone, one line per field, with a link or a path for every fact, and "not found" instead of a guess.

Example: "The user is choosing headphones under 100 euros for the train. Work on this model: {{item}}. Find the current price in the EU, how strong the noise cancelling is in independent tests, battery life, and the most common complaint in reviews from the last year. Skip sponsored lists. Report exactly these lines: Price, Noise cancelling, Battery, Complaint, each with its link. Write 'not found' if you could not confirm something."

Use the `researcher` agent for reading and `general` when something has to be changed or created. When subagents write files, give each one its own file name with `{{item}}` in it. Never let two of them edit the same file.

## 4. Start it

Call `run_swarm` once. The user confirms the start, so do not ask for permission in text as well.

The swarm works in the background. Do your own part meanwhile, for example prepare the criteria. When nothing is left to do, tell the user in one line what is running and end the reply. All reports come to you in one message when the last subagent is done. If the user asks how it goes, call `check_subagents`. Do not call it to wait.

## 5. Check what came back

- Read every status. For "failed" or "not finished", call `run_subagent` with `resume`, the id and `wait`, once. If it fails again, leave the item open.
- "Stopped by the user" stays stopped.
- Compare the reports with each other. When one stands out or two disagree on a fact that matters, check it yourself or give it to a `reviewer`.
- Do not fill gaps from memory.

## 6. Answer

- Start with the conclusion: what to pick or what was found.
- Then one table with an item per row and the same columns. Keep it to 3 or 4 columns, the screen is narrow.
- Name what is missing or unconfirmed, and link the sources that carry the conclusion.
- Do not describe how the swarm worked unless the user asks.
