package com.projectari.voting;

import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.Optional;

public class DataStore {
    private static final DateTimeFormatter AUDIT_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Path storagePath;
    private AppState state;

    public DataStore(Path storagePath) {
        this.storagePath = storagePath;
        this.state = load();
    }

    public synchronized AppState getState() {
        return state;
    }

    public synchronized String addVoter(String name, String voterId, String identityNumber, String booth,
                                        String fingerprint, String support, String notes) {
        if (findVoter(voterId).isPresent()) {
            return "This voter ID already exists.";
        }

        AppState.Voter voter = new AppState.Voter();
        voter.name = name;
        voter.voterId = voterId;
        voter.identityNumber = identityNumber;
        voter.booth = booth;
        voter.fingerprint = fingerprint;
        voter.support = support;
        voter.notes = notes;
        voter.hasVoted = false;

        state.voters.add(voter);
        addAudit("Voter " + name + " (" + voterId + ") was added to the registry.");
        save();
        return null;
    }

    public synchronized String addCandidate(String name, String candidateId, String party, String symbol, String agenda) {
        if (findCandidate(candidateId).isPresent()) {
            return "This candidate ID already exists.";
        }

        AppState.Candidate candidate = new AppState.Candidate();
        candidate.name = name;
        candidate.candidateId = candidateId;
        candidate.party = party;
        candidate.symbol = symbol;
        candidate.agenda = agenda;
        candidate.votes = 0;

        state.candidates.add(candidate);
        addAudit("Candidate " + name + " (" + candidateId + ") was added to the election.");
        save();
        return null;
    }

    public synchronized VerificationResult verifyVoter(String voterId, String fingerprint, String mode,
                                                       String helperName, String helperRelation) {
        Optional<AppState.Voter> voterOptional = findVoter(voterId);
        if (voterOptional.isEmpty()) {
            return VerificationResult.error("Voter record not found.");
        }

        AppState.Voter voter = voterOptional.get();
        if (voter.hasVoted) {
            return VerificationResult.error("This voter already cast a vote. Duplicate voting is blocked.");
        }

        if (!voter.fingerprint.equalsIgnoreCase(fingerprint)) {
            addAudit("Failed fingerprint check for voter ID " + voterId + ".");
            save();
            return VerificationResult.error("Fingerprint code does not match this voter record.");
        }

        if (!"Standard".equalsIgnoreCase(mode)
            && (helperName == null || helperName.isBlank() || helperRelation == null || helperRelation.isBlank())) {
            return VerificationResult.error("Please enter helper name and relationship for assisted voting modes.");
        }

        String supportText = "Standard".equalsIgnoreCase(mode)
            ? "Standard booth access enabled."
            : mode + " verified with helper " + helperName + " (" + helperRelation + ").";
        addAudit("Voter " + voter.name + " (" + voterId + ") passed fingerprint verification.");
        save();
        return VerificationResult.success(voter, supportText);
    }

    public synchronized VoteResult castVote(String voterId, String fingerprint, String candidateId, String mode,
                                            String helperName, String helperRelation, String supportInfo) {
        VerificationResult verificationResult = verifyVoter(voterId, fingerprint, mode, helperName, helperRelation);
        if (!verificationResult.success) {
            return VoteResult.error(verificationResult.message);
        }

        AppState.Voter voter = verificationResult.voter;
        Optional<AppState.Candidate> candidateOptional = findCandidate(candidateId);
        if (candidateOptional.isEmpty()) {
            return VoteResult.error("Candidate data is missing.");
        }

        AppState.Candidate candidate = candidateOptional.get();
        voter.hasVoted = true;
        candidate.votes += 1;

        AppState.VoteRecord voteRecord = new AppState.VoteRecord();
        voteRecord.timestamp = LocalDateTime.now().format(AUDIT_TIME);
        voteRecord.voterId = voter.voterId;
        voteRecord.candidateId = candidate.candidateId;
        voteRecord.candidateName = candidate.name;
        voteRecord.mode = mode;
        voteRecord.verification = "Fingerprint Verified";
        voteRecord.additionalInfo = buildAdditionalInfo(voter, mode, helperName, helperRelation, supportInfo);
        state.voteRecords.add(0, voteRecord);
        if (state.voteRecords.size() > 20) {
            state.voteRecords.remove(state.voteRecords.size() - 1);
        }

        addAudit("Vote recorded for " + voter.name + " in favor of " + candidate.name + ".");
        save();
        return VoteResult.success(candidate.name);
    }

    public synchronized void reset() {
        state = createDefaultState();
        save();
    }

    public synchronized int getTotalVotes() {
        return state.candidates.stream().mapToInt(candidate -> candidate.votes).sum();
    }

    public synchronized Optional<AppState.Candidate> getLeadingCandidate() {
        return state.candidates.stream().max(Comparator.comparingInt(candidate -> candidate.votes));
    }

    private String buildAdditionalInfo(AppState.Voter voter, String mode, String helperName,
                                       String helperRelation, String supportInfo) {
        if ("Standard".equalsIgnoreCase(mode)) {
            if (supportInfo != null && !supportInfo.isBlank()) {
                return supportInfo;
            }
            if (voter.notes != null && !voter.notes.isBlank()) {
                return voter.notes;
            }
            return "Standard voting flow.";
        }

        String helperText = (helperName == null ? "" : helperName) + " (" + (helperRelation == null ? "" : helperRelation) + ")";
        if (supportInfo != null && !supportInfo.isBlank()) {
            return helperText + " - " + supportInfo;
        }
        return helperText;
    }

    private Optional<AppState.Voter> findVoter(String voterId) {
        return state.voters.stream()
            .filter(voter -> voter.voterId.equalsIgnoreCase(voterId))
            .findFirst();
    }

    private Optional<AppState.Candidate> findCandidate(String candidateId) {
        return state.candidates.stream()
            .filter(candidate -> candidate.candidateId.equalsIgnoreCase(candidateId))
            .findFirst();
    }

    private void addAudit(String message) {
        state.auditLog.add(0, LocalDateTime.now().format(AUDIT_TIME) + ": " + message);
        if (state.auditLog.size() > 20) {
            state.auditLog.remove(state.auditLog.size() - 1);
        }
    }

    private AppState load() {
        try {
            Files.createDirectories(storagePath.getParent());
            if (!Files.exists(storagePath)) {
                AppState defaultState = createDefaultState();
                writeState(defaultState);
                return defaultState;
            }
            try (InputStream inputStream = Files.newInputStream(storagePath);
                 ObjectInputStream objectInputStream = new ObjectInputStream(inputStream)) {
                return (AppState) objectInputStream.readObject();
            }
        } catch (Exception exception) {
            return createDefaultState();
        }
    }

    private void save() {
        try {
            writeState(state);
        } catch (IOException ignored) {
        }
    }

    private void writeState(AppState currentState) throws IOException {
        Files.createDirectories(storagePath.getParent());
        try (OutputStream outputStream = Files.newOutputStream(storagePath);
             ObjectOutputStream objectOutputStream = new ObjectOutputStream(outputStream)) {
            objectOutputStream.writeObject(currentState);
        }
    }

    private AppState createDefaultState() {
        AppState defaultState = new AppState();

        addDefaultVoter(defaultState, "Aarav Kumar", "VTR-1028", "ID-700128", "07", "FP-1028",
            "None", "Standard booth access.");
        addDefaultVoter(defaultState, "Meera Devi", "VTR-1854", "ID-700854", "11", "FP-1854",
            "Paralyzed Assisted Mode", "Helper approval required at booth.");
        addDefaultVoter(defaultState, "Sanjay Patel", "VTR-2110", "ID-701210", "03", "FP-2110",
            "Remote Medical Support", "Remote supervision enabled.");

        addDefaultCandidate(defaultState, "Anika Rao", "CAN-11", "People First", "Leaf", "Healthcare and roads");
        addDefaultCandidate(defaultState, "David Thomas", "CAN-12", "Future Voice", "Torch", "Jobs and digital services");
        addDefaultCandidate(defaultState, "Farah Ali", "CAN-13", "Citizen Union", "River", "Education and safety");

        defaultState.auditLog.add("System ready for election setup.");
        defaultState.auditLog.add("Default voter and candidate records loaded.");
        return defaultState;
    }

    private void addDefaultVoter(AppState appState, String name, String voterId, String identityNumber,
                                 String booth, String fingerprint, String support, String notes) {
        AppState.Voter voter = new AppState.Voter();
        voter.name = name;
        voter.voterId = voterId;
        voter.identityNumber = identityNumber;
        voter.booth = booth;
        voter.fingerprint = fingerprint;
        voter.support = support;
        voter.notes = notes;
        voter.hasVoted = false;
        appState.voters.add(voter);
    }

    private void addDefaultCandidate(AppState appState, String name, String candidateId,
                                     String party, String symbol, String agenda) {
        AppState.Candidate candidate = new AppState.Candidate();
        candidate.name = name;
        candidate.candidateId = candidateId;
        candidate.party = party;
        candidate.symbol = symbol;
        candidate.agenda = agenda;
        candidate.votes = 0;
        appState.candidates.add(candidate);
    }

    public static class VerificationResult {
        public final boolean success;
        public final String message;
        public final AppState.Voter voter;

        private VerificationResult(boolean success, String message, AppState.Voter voter) {
            this.success = success;
            this.message = message;
            this.voter = voter;
        }

        public static VerificationResult success(AppState.Voter voter, String message) {
            return new VerificationResult(true, message, voter);
        }

        public static VerificationResult error(String message) {
            return new VerificationResult(false, message, null);
        }
    }

    public static class VoteResult {
        public final boolean success;
        public final String message;
        public final String candidateName;

        private VoteResult(boolean success, String message, String candidateName) {
            this.success = success;
            this.message = message;
            this.candidateName = candidateName;
        }

        public static VoteResult success(String candidateName) {
            return new VoteResult(true, "Vote recorded successfully.", candidateName);
        }

        public static VoteResult error(String message) {
            return new VoteResult(false, message, null);
        }
    }
}
