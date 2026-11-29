---
name: Review only completed work, not missing features
description: When judging/rating code, evaluate only what is actually implemented. Do not count unfinished/intentionally-deferred work against the score.
type: feedback
originSessionId: 35de6032-fd63-40f7-a218-a2d6f1ee7c8e
---
When the user asks for a code review, rating, or judgment, evaluate ONLY the code that is actually complete. Do not list missing features (tests, Swagger, refresh tokens, rate limiting, etc.) as "misses" or deduct for them unless the user indicates that work is supposed to be done.

**Why:** The user called me out for mixing "unfinished / intentionally deferred" items into a review of what was "done till now." They want signal on their *delivered* craft, not a wishlist of everything the project is still missing.

**How to apply:** For reviews/ratings, split by what's shipped vs. what's planned. Score only the shipped slice. Save roadmap/wishlist items for a separate "what's next" conversation.
