const byId = id => document.getElementById(id);
const pickup = {
    question: byId("question").textContent,
    context: byId("context").textContent,
    first: byId("first").textContent,
    second: byId("second").textContent,
    reason: "Staying with your coach is the safer plan. Either message could carry those digits. Call Dad using the number you already have.",
    fallback: "No answer? Tell your coach, “I’m supposed to wait here. Can you help me call my other grown-up?”"
};
const payment = {
    question: "Which message came from your child?",
    context: "Imagine hearing either of these messages from a new number. You recognise the voice.",
    first: "“I missed the train. Please send €40 to this account for a taxi.”",
    second: "“I missed the train. Can you call me on my usual number?”",
    reason: "A familiar voice and a matching code can be relayed. Call your child from your saved contacts before you send any money.",
    fallback: "No answer? Call someone who can check on them. Try saying, “I’ll help. Let me call you back first.”"
};
let scene = pickup;
const answers = byId("answers");
const refresh = byId("refresh");
const choices = answers.querySelectorAll("button");

function resetAnswer() {
    choices.forEach(item => item.removeAttribute("aria-pressed"));
    for (const id of ["verdict", "reason", "fallback"]) byId(id).textContent = "";
}

async function getSample() {
    resetAnswer();
    refresh.disabled = true;
    answers.disabled = true;
    byId("status").textContent = "Getting a public sample…";
    document.querySelectorAll(".sample span").forEach(node => node.textContent = "—");
    try {
        const response = await fetch("/api/practice", {cache: "no-store", signal: AbortSignal.timeout(8000)});
        if (!response.ok) throw new Error();
        const sample = await response.json();
        if (!/^[0-9]{6}$/.test(sample.code) || !Number.isSafeInteger(sample.epochSecond)) throw new Error();
        const time = new Date(sample.epochSecond * 1000).toISOString().slice(11, 19);
        document.querySelectorAll(".sample span").forEach(node => node.textContent = sample.code);
        byId("status").textContent = "Public sample at " + time + " UTC · Frozen for discussion";
        answers.disabled = false;
        refresh.textContent = "Refresh code";
    } catch {
        byId("status").textContent = "Couldn’t load the sample. Check your connection and try again.";
        refresh.textContent = "Try again";
    } finally {
        refresh.disabled = false;
    }
}

const situations = document.querySelectorAll("[data-scene]");
for (const button of situations) {
    button.addEventListener("click", () => {
        scene = button.dataset.scene === "pickup" ? pickup : payment;
        situations.forEach(item => item.setAttribute("aria-pressed", item === button));
        for (const id of ["question", "context", "first", "second"]) byId(id).textContent = scene[id];
        resetAnswer();
    });
}
for (const button of choices) {
    button.addEventListener("click", () => {
        choices.forEach(item => item.setAttribute("aria-pressed", item === button));
        byId("verdict").textContent = button.value === "unsure"
            ? "Right. The code can’t tell you who spoke."
            : "Look again. Both messages have the same code.";
        byId("reason").textContent = scene.reason;
        byId("fallback").textContent = scene.fallback;
        byId("result").scrollIntoView({block: "nearest"});
    });
}
refresh.addEventListener("click", getSample);
getSample();
