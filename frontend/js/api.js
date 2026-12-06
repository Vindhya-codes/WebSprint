async function apiFetch(endpoint, options = {}) {

    const token = getToken();

    const headers = {
        "Content-Type": "application/json",
        ...(options.headers || {})
    };

    if (token) {
        headers["Authorization"] = `Bearer ${token}`;
    }

    const response = await fetch(
        `${API_BASE_URL}${endpoint}`,
        {
            ...options,
            headers
        }
    );

    if (!response.ok) {

        // Expired token, or the account was deleted: send the user back to
        // login instead of leaving a page full of failed requests.
        if (response.status === 401) {
            clearToken();
            window.location.href = "login.html";
        }

        // Try to read the server's error body (e.g. { "error": "..." })
        // so callers that want a specific message can show one. Kept
        // optional/best-effort — existing callers that only relied on
        // the generic "API Error: <status>" message are unaffected.
        let body = null;
        try {
            body = await response.clone().json();
        } catch (parseError) {
            body = null;
        }

        const error = new Error(`API Error: ${response.status}`);
        error.status = response.status;
        error.body = body;
        throw error;
    }

    return response.json();
}


/* =====================================================
   CONTENT CACHE

   Levels, lessons and questions are the same for every user
   and almost never change, so there's no reason to download
   them again each time a page opens. This keeps them:
     - in memory (instant, shared by every call on this page)
     - in sessionStorage (survives going dashboard -> roadmap
       -> lesson; cleared when the tab closes)
   for 10 minutes. Calls made at the same moment share ONE
   request, and a failed request is never cached.
   Each caller gets its own copy, so changing the result
   can't corrupt what other pages receive.
===================================================== */

const CONTENT_CACHE_TTL_MS = 10 * 60 * 1000;
const _contentCache = new Map();

function cachedContent(key, loader) {

    const now = Date.now();
    const hit = _contentCache.get(key);

    if (hit && now - hit.time < CONTENT_CACHE_TTL_MS) {
        return hit.promise.then(v => structuredClone(v));
    }

    try {
        const raw = sessionStorage.getItem("ws-cache:" + key);
        if (raw) {
            const saved = JSON.parse(raw);
            if (now - saved.time < CONTENT_CACHE_TTL_MS) {
                const promise = Promise.resolve(saved.value);
                _contentCache.set(key, { time: saved.time, promise });
                return promise.then(v => structuredClone(v));
            }
        }
    } catch (e) { /* storage unavailable or corrupt: just fetch */ }

    const promise = loader()
        .then(value => {
            try {
                sessionStorage.setItem(
                    "ws-cache:" + key,
                    JSON.stringify({ time: Date.now(), value })
                );
            } catch (e) { /* storage full/blocked: memory cache still works */ }
            return value;
        })
        .catch(error => {
            _contentCache.delete(key);
            throw error;
        });

    _contentCache.set(key, { time: now, promise });

    return promise.then(v => structuredClone(v));
}


/* =====================================================
   GET ALL LEVELS FOR A SUBJECT
===================================================== */

async function getLevels(subject = "HTML") {

    return cachedContent(
        `levels:${subject}`,
        () => apiFetch(
            `/api/subjects/${encodeURIComponent(subject)}/levels`
        )
    );

}


/* =====================================================
   GET LESSON
===================================================== */

async function getLesson(levelId) {

    return cachedContent(
        `lesson:${levelId}`,
        () => apiFetch(`/api/levels/${levelId}/lesson`)
    );

}


/* =====================================================
   GET QUESTIONS
===================================================== */

async function getQuestions(levelId) {

    return cachedContent(
        `questions:${levelId}`,
        () => apiFetch(`/api/levels/${levelId}/questions`)
    );

}


/* =====================================================
   SUBMIT ANSWER

   Instant per-question right/wrong feedback only. Doesn't
   touch progress, XP or streaks — see submitLevelAttempt
   for that.
===================================================== */

async function submitAnswer(levelId, questionId, optionId) {

    return apiFetch(
        `/api/levels/${levelId}/questions/${questionId}/answer`,
        {
            method: "POST",

            body: JSON.stringify({
                optionId: optionId
            })
        }
    );

}


/* =====================================================
   SUBMIT LEVEL ATTEMPT

   The real scoring call. Sends every answer for the level
   at once; the server grades it, updates progress, awards
   XP (level-completed / perfect-score / streak-bonus),
   extends the streak and unlocks the next level. Returns a
   SubmitResultResponse — see js/progress.js for the shape.
===================================================== */

async function submitLevelAttempt(levelId, answers) {

    return apiFetch(
        `/api/levels/${levelId}/attempts`,
        {
            method: "POST",

            body: JSON.stringify({
                answers: answers
            })
        }
    );

}


/* =====================================================
   GET PROGRESS

   Every level, with this user's real status (locked /
   unlocked / completed), best score and attempt count.
===================================================== */

async function getMyProgress() {

    return apiFetch(`/api/progress`);

}


/* =====================================================
   GET STATS

   { totalXp, currentStreak, longestStreak } for the
   logged-in user.
===================================================== */

async function getMyStats() {

    return apiFetch(`/api/me/stats`);

}


/* =====================================================
   ANSWER REVEAL

   Marks the correct option green and (if different) the
   picked option red. Relies on button.dataset.optionId and
   result.correctOptionId from the /answer endpoint.
===================================================== */

function markAnswerOptions(container, pickedOptionId, result) {

    const correctId = Number(
        result.correct ? pickedOptionId : result.correctOptionId
    );

    container.querySelectorAll(".quiz-option").forEach(btn => {

        const id = Number(btn.dataset.optionId);

        if (id === correctId) {
            btn.classList.add("is-correct");
        }
        else if (id === Number(pickedOptionId)) {
            btn.classList.add("is-wrong");
        }

    });

}


/* =====================================================
   LESSON LOCKING

   Used to be tracked client-side in localStorage. Now that
   the backend has real per-user progress (locked/unlocked/
   completed, persisted, synced across devices), lock state
   comes from js/progress.js (isLevelCompleted/isLevelLocked
   backed by getMyProgress()) instead. Nothing here anymore —
   kept as a marker in case any old code still imports this
   file expecting these names.
===================================================== */

/* =====================================================
   PLACEMENT TEST ("genre test")

   getPlacementQuestions(): every question across all 3
   subjects, each tagged with subjectCode. Public endpoint.

   submitPlacementTest(answers): answers is a flat array of
   { questionId, optionId } covering every subject at once.
   Server grades each subject, backfills level progress to
   match, and returns per-subject results.
===================================================== */

async function getPlacementQuestions() {

    return apiFetch(`/api/placement-test/questions`);

}

// { taken: true/false } — whether the logged-in user has already completed
// the placement test (it's one-time only; see js/home.js and placement-test.js).
async function getPlacementStatus() {

    return apiFetch(`/api/placement-test/status`);

}

async function submitPlacementTest(answers) {

    return apiFetch(
        `/api/placement-test/submit`,
        {
            method: "POST",

            body: JSON.stringify({
                answers: answers
            })
        }
    );

}