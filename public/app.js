let verifiedVoterId = "";
let selectedCandidateId = "";

function scrollToSection(id) {
    document.getElementById(id).scrollIntoView({ behavior: "smooth" });
}

function escapeHtml(value) {
    return String(value ?? "")
        .replaceAll("&", "&amp;")
        .replaceAll("<", "&lt;")
        .replaceAll(">", "&gt;")
        .replaceAll('"', "&quot;")
        .replaceAll("'", "&#39;");
}

function setMessage(id, type, text) {
    const element = document.getElementById(id);
    element.className = type;
    element.textContent = text;
}

function formBody(formData) {
    return new URLSearchParams(formData).toString();
}

async function apiFetch(url, options = {}) {
    const response = await fetch(url, options);
    const data = await response.json();
    if (!response.ok || data.success === false) {
        throw new Error(data.message || "Request failed.");
    }
    return data;
}

async function loadSummary() {
    const data = await apiFetch("/api/summary");
    document.getElementById("electionStatus").textContent = data.electionStatus;
    document.getElementById("metricVoters").textContent = data.registeredVoters;
    document.getElementById("metricCandidates").textContent = data.candidateCount;
    document.getElementById("metricVotes").textContent = data.votesCast;
}

async function loadVoters() {
    const voters = await apiFetch("/api/voters");
    const body = document.getElementById("voterTableBody");
    body.innerHTML = "";
    voters.forEach((voter) => {
        const row = document.createElement("tr");
        row.innerHTML = `<td>${escapeHtml(voter.name)}</td><td>${escapeHtml(voter.voterId)}</td><td>${escapeHtml(voter.identityNumber)}</td><td>${escapeHtml(voter.booth)}</td><td>${escapeHtml(voter.fingerprint)}</td><td>${escapeHtml(voter.support)}</td><td>${voter.hasVoted ? "Yes" : "No"}</td>`;
        body.appendChild(row);
    });
}

async function loadCandidates() {
    const candidates = await apiFetch("/api/candidates");
    const body = document.getElementById("candidateTableBody");
    const options = document.getElementById("candidateOptions");
    body.innerHTML = "";
    options.innerHTML = "";

    candidates.forEach((candidate) => {
        const row = document.createElement("tr");
        row.innerHTML = `<td>${escapeHtml(candidate.name)}</td><td>${escapeHtml(candidate.candidateId)}</td><td>${escapeHtml(candidate.party)}</td><td>${escapeHtml(candidate.symbol)}</td><td>${escapeHtml(candidate.agenda)}</td>`;
        body.appendChild(row);

        const option = document.createElement("div");
        option.className = `candidate-option${selectedCandidateId === candidate.candidateId ? " selected" : ""}`;
        option.tabIndex = 0;
        option.innerHTML = `<h4>${escapeHtml(candidate.name)}</h4><small>${escapeHtml(candidate.party)} | Symbol: ${escapeHtml(candidate.symbol)}</small><small>${escapeHtml(candidate.agenda)}</small>`;
        option.onclick = () => selectCandidate(candidate.candidateId);
        option.onkeydown = (event) => {
            if (event.key === "Enter" || event.key === " ") {
                event.preventDefault();
                selectCandidate(candidate.candidateId);
            }
        };
        options.appendChild(option);
    });
}

async function loadResults() {
    const data = await apiFetch("/api/results");
    const board = document.getElementById("resultBoard");
    const tableBody = document.getElementById("resultTableBody");

    board.innerHTML = "";
    tableBody.innerHTML = "";

    data.results.forEach((candidate) => {
        const row = document.createElement("div");
        row.className = "result-row";
        row.innerHTML = `<div class="result-head"><strong>${escapeHtml(candidate.name)}</strong><span>${candidate.votes} votes | ${candidate.percentage}%</span></div><div class="bar"><span style="width:${candidate.percentage}%"></span></div>`;
        board.appendChild(row);

        const tableRow = document.createElement("tr");
        tableRow.innerHTML = `<td>${escapeHtml(candidate.name)}</td><td>${escapeHtml(candidate.party)}</td><td>${candidate.votes}</td><td>${candidate.percentage}%</td>`;
        tableBody.appendChild(tableRow);
    });

    document.getElementById("totalVotesText").textContent = `${data.totalVotes} votes recorded`;
    document.getElementById("leaderText").textContent = data.totalVotes > 0 ? data.leader : "No votes yet";
}

async function loadAudit() {
    const auditEntries = await apiFetch("/api/audit");
    const auditLog = document.getElementById("auditLog");
    auditLog.innerHTML = "";
    auditEntries.forEach((entry) => {
        const item = document.createElement("div");
        item.className = "list-item";
        item.textContent = entry;
        auditLog.appendChild(item);
    });
}

async function loadVoteRecords() {
    const voteRecords = await apiFetch("/api/vote-records");
    const body = document.getElementById("voteLogBody");
    body.innerHTML = "";

    if (!voteRecords.length) {
        const row = document.createElement("tr");
        row.innerHTML = `<td colspan="6">No vote records yet.</td>`;
        body.appendChild(row);
        return;
    }

    voteRecords.forEach((record) => {
        const row = document.createElement("tr");
        row.innerHTML = `<td>${escapeHtml(record.timestamp)}</td><td>${escapeHtml(record.voterId)}</td><td>${escapeHtml(record.candidateName)}</td><td>${escapeHtml(record.mode)}</td><td>${escapeHtml(record.verification)}</td><td>${escapeHtml(record.additionalInfo)}</td>`;
        body.appendChild(row);
    });
}

async function refreshAll() {
    await Promise.all([
        loadSummary(),
        loadVoters(),
        loadCandidates(),
        loadResults(),
        loadAudit(),
        loadVoteRecords()
    ]);
}

function selectCandidate(candidateId) {
    selectedCandidateId = candidateId;
    loadCandidates().catch((error) => setMessage("voteMessage", "warning", error.message));
}

function toggleAssistFields() {
    const mode = document.getElementById("voteMode").value;
    document.getElementById("assistFields").style.display = mode === "Standard" ? "none" : "grid";
}

async function handleVoterSubmit(event) {
    event.preventDefault();
    try {
        const formData = new FormData(event.target);
        const result = await apiFetch("/api/voters", {
            method: "POST",
            headers: { "Content-Type": "application/x-www-form-urlencoded;charset=UTF-8" },
            body: formBody(formData)
        });
        event.target.reset();
        setMessage("voterAdminMessage", "message", result.message);
        await refreshAll();
    } catch (error) {
        setMessage("voterAdminMessage", "warning", error.message);
    }
}

async function handleCandidateSubmit(event) {
    event.preventDefault();
    try {
        const formData = new FormData(event.target);
        const result = await apiFetch("/api/candidates", {
            method: "POST",
            headers: { "Content-Type": "application/x-www-form-urlencoded;charset=UTF-8" },
            body: formBody(formData)
        });
        event.target.reset();
        setMessage("candidateAdminMessage", "message", result.message);
        await refreshAll();
    } catch (error) {
        setMessage("candidateAdminMessage", "warning", error.message);
    }
}

async function verifyVoter() {
    try {
        const voteForm = document.getElementById("voteForm");
        const formData = new FormData(voteForm);
        const result = await apiFetch("/api/verify", {
            method: "POST",
            headers: { "Content-Type": "application/x-www-form-urlencoded;charset=UTF-8" },
            body: formBody(formData)
        });

        verifiedVoterId = result.voter.voterId;
        document.getElementById("verifyBadge").textContent = "Fingerprint Verified";
        document.getElementById("verifyBadge").className = "status";
        setMessage("voteMessage", "message", result.message);
    } catch (error) {
        verifiedVoterId = "";
        document.getElementById("verifyBadge").textContent = "Verification Failed";
        document.getElementById("verifyBadge").className = "status pending";
        setMessage("voteMessage", "warning", error.message);
    }
}

async function castVote() {
    if (!verifiedVoterId) {
        setMessage("voteMessage", "warning", "Verify the voter fingerprint first.");
        return;
    }
    if (!selectedCandidateId) {
        setMessage("voteMessage", "warning", "Please select one candidate before submitting the vote.");
        return;
    }

    try {
        const voteForm = document.getElementById("voteForm");
        const formData = new FormData(voteForm);
        formData.set("candidateId", selectedCandidateId);
        const result = await apiFetch("/api/votes", {
            method: "POST",
            headers: { "Content-Type": "application/x-www-form-urlencoded;charset=UTF-8" },
            body: formBody(formData)
        });

        voteForm.reset();
        toggleAssistFields();
        verifiedVoterId = "";
        selectedCandidateId = "";
        document.getElementById("verifyBadge").textContent = "Verification Required";
        document.getElementById("verifyBadge").className = "status pending";
        setMessage("voteMessage", "message", result.message);
        await refreshAll();
    } catch (error) {
        setMessage("voteMessage", "warning", error.message);
    }
}

async function resetDemo() {
    try {
        const result = await apiFetch("/api/reset", {
            method: "POST"
        });
        verifiedVoterId = "";
        selectedCandidateId = "";
        document.getElementById("verifyBadge").textContent = "Verification Required";
        document.getElementById("verifyBadge").className = "status pending";
        setMessage("voteMessage", "info", result.message);
        await refreshAll();
    } catch (error) {
        setMessage("voteMessage", "warning", error.message);
    }
}

document.getElementById("voteMode").addEventListener("change", toggleAssistFields);
document.getElementById("voterForm").addEventListener("submit", handleVoterSubmit);
document.getElementById("candidateForm").addEventListener("submit", handleCandidateSubmit);
document.getElementById("verifyButton").addEventListener("click", verifyVoter);
document.getElementById("submitVoteButton").addEventListener("click", castVote);
document.getElementById("resetDemoButton").addEventListener("click", resetDemo);

toggleAssistFields();
refreshAll().catch((error) => {
    setMessage("voteMessage", "warning", `Could not connect to the Java backend. ${error.message}`);
});
