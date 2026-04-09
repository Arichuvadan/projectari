package com.projectari.voting;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class AppState implements Serializable {
    private static final long serialVersionUID = 1L;

    public final List<Voter> voters = new ArrayList<>();
    public final List<Candidate> candidates = new ArrayList<>();
    public final List<VoteRecord> voteRecords = new ArrayList<>();
    public final List<String> auditLog = new ArrayList<>();

    public static class Voter implements Serializable {
        private static final long serialVersionUID = 1L;

        public String name;
        public String voterId;
        public String identityNumber;
        public String booth;
        public String fingerprint;
        public String support;
        public String notes;
        public boolean hasVoted;
    }

    public static class Candidate implements Serializable {
        private static final long serialVersionUID = 1L;

        public String name;
        public String candidateId;
        public String party;
        public String symbol;
        public String agenda;
        public int votes;
    }

    public static class VoteRecord implements Serializable {
        private static final long serialVersionUID = 1L;

        public String timestamp;
        public String voterId;
        public String candidateId;
        public String candidateName;
        public String mode;
        public String verification;
        public String additionalInfo;
    }
}
