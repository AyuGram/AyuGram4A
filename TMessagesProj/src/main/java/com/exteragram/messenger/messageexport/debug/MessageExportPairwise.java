/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messageexport.debug;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

final class MessageExportPairwise {

    private final int[] sizes;
    private final boolean[][][][] covered;
    private final Random random;
    private final ArrayList<Integer> order = new ArrayList<>();

    private MessageExportPairwise(int[] sizes, long seed) {
        this.sizes = sizes;
        this.random = new Random(seed);
        covered = new boolean[sizes.length][sizes.length][][];
        for (int i = 0; i < sizes.length; i++) {
            order.add(i);
            for (int j = i + 1; j < sizes.length; j++) {
                covered[i][j] = new boolean[sizes[i]][sizes[j]];
            }
        }
    }

    static ArrayList<int[]> generate(int[] sizes, long seed) {
        return new MessageExportPairwise(sizes, seed).generate();
    }

    private ArrayList<int[]> generate() {
        ArrayList<int[]> rows = new ArrayList<>();
        for (int i = 0; i < sizes.length; i++) {
            for (int j = i + 1; j < sizes.length; j++) {
                for (int a = 0; a < sizes[i]; a++) {
                    for (int b = 0; b < sizes[j]; b++) {
                        if (!covered[i][j][a][b]) {
                            rows.add(createRow(i, a, j, b));
                        }
                    }
                }
            }
        }
        return rows;
    }

    private int[] createRow(int i, int a, int j, int b) {
        int[] row = new int[sizes.length];
        boolean[] set = new boolean[sizes.length];
        row[i] = a;
        row[j] = b;
        set[i] = set[j] = true;
        Collections.shuffle(order, random);
        for (int factor : order) {
            if (set[factor]) {
                continue;
            }
            int best = 0;
            int bestScore = -1;
            int ties = 0;
            for (int value = 0; value < sizes[factor]; value++) {
                int score = 0;
                for (int other = 0; other < sizes.length; other++) {
                    if (set[other] && !isCovered(factor, value, other, row[other])) {
                        score++;
                    }
                }
                if (score > bestScore) {
                    bestScore = score;
                    best = value;
                    ties = 1;
                } else if (score == bestScore && random.nextInt(++ties) == 0) {
                    best = value;
                }
            }
            row[factor] = best;
            set[factor] = true;
        }
        for (int x = 0; x < sizes.length; x++) {
            for (int y = x + 1; y < sizes.length; y++) {
                covered[x][y][row[x]][row[y]] = true;
            }
        }
        return row;
    }

    private boolean isCovered(int i, int a, int j, int b) {
        return i < j ? covered[i][j][a][b] : covered[j][i][b][a];
    }
}
