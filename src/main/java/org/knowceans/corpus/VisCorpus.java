/*
 * (C) Copyright 2005-2011, Gregor Heinrich (gregor :: arbylon : net) \
 * (This file is part of the knowceans-ilda experimental software package
 */
/*
 * knowceans-ilda is free software; you can redistribute it and/or modify it 
 * under the terms of the GNU General Public License as published by the Free 
 * Software Foundation; either version 3 of the License, or (at your option) 
 * any later version.
 */
/*
 * knowceans-ilda is distributed in the hope that it will be useful, but WITHOUT 
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS 
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 */
/*
 * You should have received a copy of the GNU General Public License along with
 * this program; if not, write to the Free Software Foundation, Inc., 59 Temple
 * Place, Suite 330, Boston, MA 02111-1307 USA
 */
package org.knowceans.corpus;

import org.knowceans.util.RandomSamplers;

public class VisCorpus {

	/**
	 * this generates a corpus with M documents and Nm words each, using 2K
	 * topics and defining the topic distributions as rows and columns of a K^2
	 * term matrix. This re-enacts the synthesised data set in Griffiths and
	 * Steyvers (2004).
	 * 
	 * @param M
	 * @param Nm
	 * @return
	 */
	public static NumCorpus generateLdaCorpus(int K, int M, int Nm) {
		return generateLdaCorpus(K, M, Nm, null);
	}

	/**
	 * 2026 fix: the same with a given random number generator, so the bars
	 * corpus can be reproduced (the original always used an unseeded one)
	 * 
	 * @param rand
	 *            random number generator, null for an unseeded one
	 */
	public static NumCorpus generateLdaCorpus(int K, int M, int Nm,
			java.util.Random rand) {
		NumCorpus nc = new NumCorpus();
		nc.docs = new Document[M];
		int K2 = K >> 1;
		nc.numTerms = K2 * K2;
		nc.numDocs = M;
		nc.numWords = M * Nm;

		// LDA generative process with trivial parameters
		// create phi
		double[][] phi = new double[K][nc.numTerms];
		for (int k = 0; k < K2; k++) {
			for (int i = 0; i < K2; i++) {
				// rows
				phi[k][i + k * K2] = 1. / K2;
				// columns
				phi[k + K2][i * K2 + k] = 1. / K2;
			}
		}
		RandomSamplers samp = rand == null ? new RandomSamplers()
				: new RandomSamplers(rand);
		for (int m = 0; m < M; m++) {
			double[] theta = samp.randDir(1., K);
			int[] doc = new int[Nm];
			for (int n = 0; n < Nm; n++) {
				int z = samp.randMult(theta);
				doc[n] = samp.randMult(phi[z]);
			}
			Document d = new Document();
			d.setWords(doc);
			d.compile();
			nc.docs[m] = d;
		}
		return nc;
	}

	/**
	 * 2026: the bars data of the HDP demo of Teh's npbayes package (testbars,
	 * genbars; re-implemented from its description): imsize x imsize pixels,
	 * 2 imsize bars, each a uniform distribution over one row or column plus
	 * noise / imsize^2 on every pixel (normalised). Each document draws 1 to
	 * 3 distinct bars (uniformly), mixes them equally and draws Nm words. The
	 * demo uses imsize 5, noise 0.01, M = 50, Nm = 50, a fixed base measure
	 * of 1 / imsize per pixel and Gamma(1, 1) priors on both concentration
	 * parameters. Bar k &lt; imsize is row k (terms k imsize + i), bar imsize + k
	 * column k (terms i imsize + k), as in {@link #generateLdaCorpus}.
	 */
	public static NumCorpus generateTehBarsCorpus(int imsize, double noise,
			int M, int Nm, java.util.Random rand) {
		NumCorpus nc = new NumCorpus();
		nc.docs = new Document[M];
		int V = imsize * imsize, K = 2 * imsize;
		nc.numTerms = V;
		nc.numDocs = M;
		nc.numWords = M * Nm;
		double[][] phi = new double[K][V];
		for (int k = 0; k < imsize; k++) {
			for (int i = 0; i < V; i++) {
				phi[k][i] = phi[k + imsize][i] = noise / V;
			}
			for (int i = 0; i < imsize; i++) {
				phi[k][i + k * imsize] += 1. / imsize;
				phi[k + imsize][i * imsize + k] += 1. / imsize;
			}
		}
		for (double[] p : phi) {
			double sum = 0;
			for (double x : p) sum += x;
			for (int i = 0; i < V; i++) p[i] /= sum;
		}
		RandomSamplers samp = new RandomSamplers(rand);
		for (int m = 0; m < M; m++) {
			int nb = 1 + rand.nextInt(3);
			// nb distinct bars: a partial Fisher-Yates shuffle
			int[] perm = new int[K];
			for (int k = 0; k < K; k++) perm[k] = k;
			double[] theta = new double[V];
			for (int b = 0; b < nb; b++) {
				int r = b + rand.nextInt(K - b);
				int x = perm[b];
				perm[b] = perm[r];
				perm[r] = x;
				for (int i = 0; i < V; i++) theta[i] += phi[perm[b]][i] / nb;
			}
			int[] doc = new int[Nm];
			for (int n = 0; n < Nm; n++) {
				doc[n] = samp.randMult(theta);
			}
			Document d = new Document();
			d.setWords(doc);
			d.compile();
			nc.docs[m] = d;
		}
		return nc;
	}
}
