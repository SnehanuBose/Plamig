package com.musictransfer.matching;

import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Computes normalized Levenshtein, token-based, artist, album, and duration similarity scores in [0.0, 1.0].
 */
@Component
public class SimilarityCalculator {

    public double textSimilarity(String left, String right) {
        if (left == null || right == null || left.isBlank() || right.isBlank()) {
            return 0.0;
        }
        if (left.equals(right)) {
            return 1.0;
        }
        double levenshtein = levenshteinSimilarity(left, right);
        double tokenScore = tokenOverlapSimilarity(left, right);
        return (0.55 * levenshtein) + (0.45 * tokenScore);
    }

    public double levenshteinSimilarity(String a, String b) {
        if (a == null || b == null) {
            return 0.0;
        }
        if (a.equals(b)) {
            return 1.0;
        }
        int maxLen = Math.max(a.length(), b.length());
        if (maxLen == 0) {
            return 1.0;
        }
        int distance = levenshteinDistance(a, b);
        return Math.max(0.0, 1.0 - ((double) distance / maxLen));
    }

    public int levenshteinDistance(String a, String b) {
        int n = a.length();
        int m = b.length();
        int[] prev = new int[m + 1];
        int[] curr = new int[m + 1];
        for (int j = 0; j <= m; j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= n; i++) {
            curr[0] = i;
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= m; j++) {
                int cost = (ca == b.charAt(j - 1)) ? 0 : 1;
                curr[j] = Math.min(
                        Math.min(curr[j - 1] + 1, prev[j] + 1),
                        prev[j - 1] + cost
                );
            }
            int[] tmp = prev;
            prev = curr;
            curr = tmp;
        }
        return prev[m];
    }

    public double tokenOverlapSimilarity(String left, String right) {
        Set<String> tokensA = tokenize(left);
        Set<String> tokensB = tokenize(right);
        if (tokensA.isEmpty() || tokensB.isEmpty()) {
            return 0.0;
        }
        Set<String> intersection = new HashSet<>(tokensA);
        intersection.retainAll(tokensB);
        Set<String> union = new HashSet<>(tokensA);
        union.addAll(tokensB);

        double jaccard = (double) intersection.size() / union.size();
        double containment = (double) intersection.size() / Math.min(tokensA.size(), tokensB.size());
        return (0.65 * jaccard) + (0.35 * containment);
    }

    public double durationSimilarity(int sourceDurationMs, int candidateDurationMs) {
        if (sourceDurationMs <= 0 || candidateDurationMs <= 0) {
            return 0.5;
        }
        int diffMs = Math.abs(sourceDurationMs - candidateDurationMs);
        if (diffMs <= 2_000) {
            return 1.0;
        }
        if (diffMs <= 5_000) {
            return 0.90;
        }
        if (diffMs <= 10_000) {
            return 0.72;
        }
        if (diffMs <= 20_000) {
            return 0.45;
        }
        if (diffMs <= 45_000) {
            return 0.20;
        }
        return 0.0;
    }

    public double albumSimilarity(String sourceAlbumNormalized, String candidateAlbumOrDescNormalized) {
        if (sourceAlbumNormalized == null || sourceAlbumNormalized.isBlank()
                || candidateAlbumOrDescNormalized == null || candidateAlbumOrDescNormalized.isBlank()) {
            return 0.5;
        }
        Set<String> albumTokens = tokenize(sourceAlbumNormalized);
        Set<String> candidateTokens = tokenize(candidateAlbumOrDescNormalized);
        if (albumTokens.isEmpty() || candidateTokens.isEmpty()) {
            return 0.5;
        }
        long matched = albumTokens.stream().filter(candidateTokens::contains).count();
        return (double) matched / albumTokens.size();
    }

    private Set<String> tokenize(String text) {
        return Arrays.stream(text.split("\\s+"))
                .filter(t -> !t.isBlank())
                .collect(Collectors.toSet());
    }
}
