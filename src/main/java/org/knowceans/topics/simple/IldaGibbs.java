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
package org.knowceans.topics.simple;

import static java.lang.Math.log;

import java.io.FileNotFoundException;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.SortedSet;
import java.util.TreeSet;

import org.knowceans.corpus.NumCorpus;
import org.knowceans.corpus.VisCorpus;
import org.knowceans.util.ArrayIo;
import org.knowceans.util.CokusRandom;
import org.knowceans.util.DirichletEstimation;
import org.knowceans.util.Gamma;
import org.knowceans.util.IndexQuickSort;
import org.knowceans.util.RandomSamplers;
import org.knowceans.util.StopWatch;
import org.knowceans.util.Vectors;

/**
 * LDA Gibbs sampler with nonparametric prior (HDP):
 * <p>
 * (m,k | alpha * tau | gamma), k->inf, (k,t | beta)
 * <p>
 * using Teh et al. (2006) approach for the direct assignment sampler, with
 * modular LDA parametric sampler first published by Griffiths (2002) and
 * explained in Heinrich (2005). For the original LDA paper, see Blei et al.
 * (2002).
 * <p>
 * The general idea is to retain as much as possible of the standard LDA Gibbs
 * sampler, which is possible by alternatingly sampling the finite case with K +
 * 1 topics and resampling the topic weights taking into account the current
 * assignments of data items to topics and pruning or expanding the topic set
 * accordingly.
 * <p>
 * I tried to find the (subjectively) best tradeoff between simplicity and the
 * JASA paper (Teh et al. 2006). Therefore I have only used the direct
 * assignment method.
 * <p>
 * The implementation uses lists instead of primitive arrays, but for
 * performance reasons, this may be changed to have a bound Kmax to allocate
 * fixed-size arrays, similar to a truncated DP.
 * <p>
 * 2026: the boxed lists (List&lt;Integer&gt; counts, List&lt;Double&gt; tau,
 * List&lt;int[]&gt; topic rows) are replaced by primitive arrays indexed by
 * topic id, with a capacity that doubles when the ids run out, and the
 * topic-term counts are stored term-major (nwk[t][k]), so that the weights of
 * a token read one row. The arithmetic and the order of the random draws are
 * unchanged: the chain is the same bit for bit ({@code IldaEquivalenceTest}
 * against the boxed version, kept in the tests as {@code IldaGibbsBoxed}),
 * 2.9 times faster per sweep (NIPS, K = 100 fixed: 0.79 against 2.25 s). The
 * estimate of beta from the histogram of the counts ({@link #betaHistogram})
 * removes the other main cost; together 4.8 times faster on NIPS over the
 * first 214 iterations (docs/accel.md).
 * <p>
 * Caveats: (1) Performance is not a core criterion, and OOP encapsulation is
 * ignored for compactness' sake. (2) Code still uses the likelihood function of
 * LDA, and without the hyperparameter terms.
 * <p>
 * LICENSE: GPL3, see: http://www.gnu.org/licenses/gpl-3.0.html
 * <p>
 * References:
 * <p>
 * D.M. Blei, A. Ng, M.I. Jordan. Latent Dirichlet Allocation. NIPS, 2002
 * <p>
 * T. Griffiths. Gibbs sampling in the generative model of Latent Dirichlet
 * Allocation. TR, 2002, www-psych.stanford.edu/~gruffydd/cogsci02/lda.ps
 * <p>
 * G. Heinrich. Parameter estimation for text analysis. TR, 2009,
 * www.arbylon.net/publications/textest2.pdf
 * <p>
 * G. Heinrich. "Infinite LDA" -- implementing the HDP with minimum code
 * complexity. TN2011/1, www.arbylon.net/publications/ilda.pdf
 * <p>
 * Y.W. Teh, M.I. Jordan, M.J. Beal, D.M. Blei. Hierarchical Dirichlet
 * Processes. JASA, 101:1566-1581, 2006
 * 
 * @author (c) 2008-2011 Gregor Heinrich, gregor :: arbylon : net
 * @version 0.95
 */
public class IldaGibbs implements ISimpleGibbs, ISimpleQueryGibbs, ISimplePpx {

	private static TopicMatrixPanel vis;

	/**
	 * test driver for mixture network Gibbs sampler
	 * 
	 * @param args
	 */
	public static void main(String[] args) {

		int niter = 1500, niterq = 10;
		String filebase = "nips/nips";
		// file or synthetic
		boolean usefile = false;
		// topic display panel
		boolean display = true;

		Random rand = new CokusRandom(56567651);
		NumCorpus corpus;
		if (usefile) {
			corpus = new NumCorpus(filebase + ".corpus");
			if (display) {
				// panel is K x K terms large, so let's use the sqrt.
				vis = new TopicMatrixPanel(900, 400, (int) Math.sqrt(corpus
						.getNumTerms()), 1);
			}

		} else {
			// test with generated corpus
			int K = 10;
			corpus = VisCorpus.generateLdaCorpus(K, 1000, 200);
			if (display) {
				vis = new TopicMatrixPanel(900, 400, K, 300 / K);
			}
		}

		// corpus.reduce(100, rand);
		corpus.split(10, 2, rand);
		NumCorpus train = (NumCorpus) corpus.getTrainCorpus();
		NumCorpus test = (NumCorpus) corpus.getTestCorpus();
		int[][] w = train.getDocWords(rand);
		int[][] wq = test.getDocWords(rand);
		int K0 = 0;
		int V = corpus.getNumTerms();
		double alpha = 1.;
		// beta = 1 --> K = 12,.5-->16, .1-->26@200, 75@500, 115@645 (beta
		// should be larger),
		//
		double beta = .1;
		double gamma = 1.5;

		// run sampler
		IldaGibbs gs = new IldaGibbs(w, wq, K0, V, alpha, beta, gamma, rand);
		gs.init();
		System.out.println("initialised");
		System.out.println(gs);

		// initial test
		gs.initq();
		gs.runq(niterq);
		System.out.println("perplexity = " + gs.ppx());

		StopWatch.start();
		System.out.println("starting Gibbs sampler with " + niter
				+ " iterations");

		gs.run(niter);
		System.out.println(StopWatch.format(StopWatch.stop()));

		// test
		gs.initq();
		gs.runq(niterq);
		System.out.println("perplexity = " + gs.ppx());
		System.out.println(gs);

		gs.packTopics();

		System.out.println("finished");
		System.out.println(gs);
		if (!usefile)
			try {
				PrintStream bw = new PrintStream(filebase + ".ilda.result");
				gs.print(bw, filebase, corpus.getOrigDocIds()[0],
						train.getNumWords());
				bw.close();
				System.out.println("done");
			} catch (FileNotFoundException e) {
				e.printStackTrace();
			}

	} // main

	/**
	 * print the result of the model, save topics to files
	 * 
	 * @param filebase
	 * @param docids
	 * @param W
	 */
	private void print(PrintStream out, String filebase, int[] docids, int W) {
		phi = new double[K][V];
		double[][] theta = new double[M][K];
		for (int k = 0; k < K; k++) {
			for (int t = 0; t < V; t++) {
				phi[k][t] = (nwk[t][k] + beta) / (nk[k] + beta * V);
			}
		}
		for (int m = 0; m < M; m++) {
			for (int k = 0; k < K; k++) {
				theta[m][k] = (nmk[m][k] + alpha)
						/ (w[m].length + alpha * K);
			}
		}
		LdaTopics lt = new LdaTopics(filebase, theta, phi);
		for (int m = 0; m < M; m++) {
			// no labels
			out.println(lt.printDocument(m, docids[m], 10, false, true));
			// out.println(lt.printDocument(m, docids[m], 10, true, true));
		}
		int[] kk = IndexQuickSort.sort(java.util.Arrays.copyOf(nk, K));
		IndexQuickSort.reverse(kk);
		for (int k = 0; k < K; k++) {
			out.println(String.format("%d (%2.5f / %d): %s", k, nk[kk[k]]
					/ (double) W * K, K, lt.printTopic(kk[k], 20)));
		}
		ArrayIo.saveBinaryMatrix(filebase + ".ilda.theta.zip", theta);
		ArrayIo.saveBinaryMatrix(filebase + ".ilda.phi.zip", phi);
	}

	private int[][] w;
	private int[][] wq;
	/**
	 * inactive components: index = index in count arrays, element = value in z.
	 * Filled on component removal.
	 */
	// reuse the component emptied last
	// private List<Integer> kgaps;
	// reuse component with the lowest index
	private SortedSet<Integer> kgaps;
	/**
	 * active components: value = value in z and count arrays, which should
	 * always match. This array is never removed elements from but inactive
	 * elements are set to -1. This allows to reuse components (gaps) and to
	 * keep the indices of z and counts identical.
	 */
	// private List<Integer> kactive;
	// 2026: primitive arrays instead of boxed lists (see class comment)
	/**
	 * active topic ids in the order of the sampling weights, at positions 0
	 * to K - 1
	 */
	private int[] kactive;
	// private List<Integer>[] nmk;
	/**
	 * document-topic counts nmk[m][k] by topic id
	 */
	private int[][] nmk;
	private int[][] nmkq;
	// private List<int[]> nkt;
	/**
	 * topic-term counts by term and topic id, nwk[t][k] (the original
	 * nkt.get(k)[t])
	 */
	private int[][] nwk;
	// private List<Integer> nk;
	private int[] nk;
	/**
	 * number of topic ids in use (active topics and gaps), the size of the
	 * original lists, and the capacity of the arrays by topic id
	 */
	private int Kids, cap;
	private double[][] phi;
	/**
	 * 2026 fix: root weights of the active topics for querying, normalised
	 */
	private double[] tauq;
	private int[][] z;
	private int[][] zq;

	private double[] pp;
	/**
	 * step to increase the sampling array
	 */
	public final int ppstep = 10;
	/**
	 * precision of the 2nd-level DP
	 */
	private double alpha;
	/**
	 * mean of the 2nd-level DP = sample from 1st-level DP
	 */
	// private ArrayList<Double> tau;
	private double[] tau;
	/**
	 * 2026 fix: mass of the new (unseen) topic of the root DP. The original
	 * kept it in tau at list index K, which is also the id of a topic once
	 * gaps exist (K active topics, ids up to K + gaps - 1): the new-topic mass
	 * and a topic weight overwrote each other.
	 */
	private double tauNew;
	/**
	 * parameter of root base measure (= component Dirichlet)
	 */
	private double beta;
	/**
	 * precision of root DP
	 */
	private double gamma;

	// hyperparameters for DP and Dirichlet samplers
	// Teh+06: Docs: (1, 1), M1-3: (0.1, 0.1); HMM: (1, 1)
	double aalpha = 5;
	double balpha = 0.1;
	double abeta = 0.1;
	double bbeta = 0.1;
	// Teh+06: Docs: (1, 0.1), M1-3: (5, 0.1), HMM: (1, 1)
	double agamma = 5;
	double bgamma = 0.1;
	// number of samples for parameter samplers
	int R = 10;

	/**
	 * total number of tables
	 */
	private double T;

	private Random rand;
	RandomSamplers samp;
	private int iter;
	/**
	 * 2026 fix: iterations over all calls of run(); run() reset iter per call,
	 * so chunked runs (run(50) repeatedly) never passed iter > 10 before the
	 * 11th iteration of each chunk.
	 */
	private int iterTotal;
	/**
	 * 2026: estimate beta from the histogram of the topic-term counts
	 * ({@link DirichletEstimation#estimateAlphaMapHist}): the fixpoint of the
	 * original needs digamma(beta + n_kt) for all K x V counts in every step,
	 * which took most of the time of an iteration on NIPS once K grew (over
	 * half at K = 70). Same estimate up to the order of the sums; false: the
	 * original estimator, bit for bit as the 2011 code.
	 */
	public boolean betaHistogram = true;
	/**
	 * 2026 fix: the original printed every iteration and every change of K.
	 */
	public boolean verbose = false;
	/**
	 * current number of non-empty components
	 */
	private int K;
	private int M;
	private int Mq;
	private int Wq;
	private int V;
	private boolean inited = false;
	private boolean fixedK = false;
	private boolean fixedHyper = false;
	/**
	 * 2026 fix: beta is fixed by default while alpha and gamma are sampled,
	 * as in Teh et al. (2006), whose base measure H is a fixed symmetric
	 * Dirichlet (0.5 in their text experiments). The 2011 code estimated
	 * beta (MAP, Gamma(0.1, 0.1) prior), which made K run away on NIPS:
	 * beta fell with the number of topics (0.034 at K = 89, 0.006 at K =
	 * 1018, iteration 485). The weight of a new topic for a token, alpha
	 * tau_new / V, does not depend on beta, while an existing topic that has
	 * not seen the term has weight proportional to beta / (n_k + V beta), so
	 * a smaller beta opens more topics, and smaller topics give a smaller
	 * estimate of beta. false: the 2011 estimate.
	 */
	private boolean fixedBeta = true;

	// 2026 (ROAD B2): split-merge moves and topic histories
	/**
	 * number of split-merge proposals per iteration, 0 = off (the 2011
	 * sampler)
	 */
	public int splitMerge = 0;
	/**
	 * first iteration with split-merge proposals
	 */
	public int splitMergeFrom = 0;
	/**
	 * restricted Gibbs scans after the sequential allocation of a split-merge
	 * proposal (Jain and Neal 2004); 0: the sequential allocation is the
	 * proposal (Dahl 2005)
	 */
	public int launchScans = 0;
	/**
	 * proposed and accepted splits and merges, topic births and deaths in the
	 * Gibbs sweeps, over all iterations
	 */
	public int splitsProposed, splitsAccepted, mergesProposed, mergesAccepted,
			births, deaths;
	/**
	 * serial number per topic id, increasing with every new topic, so that a
	 * reused id is a new topic
	 */
	private int[] serial = new int[0];
	private int serials;
	/**
	 * serials of topics created by a split
	 */
	private java.util.BitSet splitBorn = new java.util.BitSet();
	/**
	 * table counts per topic id of the last update of tau
	 */
	private double[] tables = new double[0];
	/**
	 * token offsets of the documents (W at index M)
	 */
	private int[] woff;

	/**
	 * parametrise gibbs sampler
	 * 
	 * @param w
	 *            word tokens
	 * @param wq
	 *            word tokens (testing)
	 * @param K
	 *            initial number of topics: may be 0 if gamma > 0.
	 * @param V
	 *            number of terms
	 * @param alpha
	 *            node A precision (document DP)
	 * @param gamma
	 *            node A precision (root DP), 0 for fixed K: plain LDA.
	 * @param beta
	 *            node B hyperparam
	 * @param rand
	 *            random number generator
	 */
	public IldaGibbs(int[][] w, int[][] wq, int K, int V, double alpha,
			double beta, double gamma, Random rand) {
		// assign
		this.w = w;
		this.wq = wq;
		// start with 0 or more topics
		this.K = K;
		this.alpha = alpha;
		this.beta = beta;
		this.gamma = gamma;
		if (gamma == 0) {
			this.fixedK = true;
		}
		this.M = w.length;
		this.Mq = wq.length;
		this.V = V;
		this.rand = rand;
		this.samp = new RandomSamplers(rand);
	}

	/**
	 * initialise Markov chain
	 */
	@SuppressWarnings("unchecked")
	public void init() {
		// allocate
		// 2026: arrays by topic id with capacity cap (see class comment)
		cap = Math.max(K, 16);
		nmk = new int[M][cap];
		nwk = new int[V][cap];
		nk = new int[cap];
		tau = new double[cap];
		kactive = new int[cap];
		z = new int[M][];
		for (int m = 0; m < M; m++) {
			z[m] = new int[w[m].length];
		}
		// indexing lists
		// kgaps = new ArrayList<Integer>();
		kgaps = new TreeSet<Integer>();
		// create mean weights
		for (int k = 0; k < K; k++) {
			kactive[k] = k;
			// set to value for fixed K
			tau[k] = 1. / K;
		}
		Kids = K;
		// tau has one dimension more
		// tau.add(1. / K);
		// 2026 fix: separate field; 1 / 0 for K = 0 was infinite
		tauNew = fixedK ? 0 : K > 0 ? 1. / K : 1.;
		pp = new double[K + ppstep];
		// 2026 (B2): token offsets, serials of the initial topics
		woff = new int[M + 1];
		for (int m = 0; m < M; m++) {
			woff[m + 1] = woff[m] + w[m].length;
		}
		for (int k = 0; k < K; k++) {
			setSerial(k);
		}
		// initialise (run without decrements because z[*][*] = -1)
		run(1);
		if (!fixedK) {
			updateTau();
		}
		inited = true;
	}

	/**
	 * initialise Markov chain for querying
	 */
	public void initq() {
		// compute parameters
		// int Kg = K + kgaps.size();
		// phi = new double[Kg][V];
		// 2026 fix: phi and the query counts are indexed by the position kk
		// in kactive, as runq() and ppx() read them; the original indexed phi
		// by topic id, which differs from kk once gaps exist.
		phi = new double[K][V];
		tauq = new double[K];
		double tsum = 0;
		for (int kk = 0; kk < K; kk++) {
			int k = kactive[kk];
			for (int t = 0; t < V; t++) {
				phi[kk][t] = (nwk[t][k] + beta) / (nk[k] + V * beta);
			}
			tauq[kk] = fixedK ? 1. / K : tau[k];
			tsum += tauq[kk];
		}
		// 2026 fix: query prior alpha tau_k, the HDP predictive for a new
		// document restricted to the known topics (the 2011 TODO in ppx());
		// the original used a symmetric alpha per topic.
		for (int kk = 0; kk < K; kk++) {
			tauq[kk] /= tsum;
		}
		// allocate
		nmkq = new int[Mq][K];
		zq = new int[Mq][];
		Wq = 0;
		// initialise
		for (int m = 0; m < Mq; m++) {
			zq[m] = new int[wq[m].length];
			for (int n = 0; n < wq[m].length; n++) {
				int k = rand.nextInt(K);
				zq[m][n] = k;
				nmkq[m][k]++;
				Wq++;
			}
		}
	}

	/**
	 * run Gibbs sampler
	 * 
	 * @param niter
	 *            number of Gibbs iterations
	 */
	public void run(int niter) {

		for (iter = 0; iter < niter; iter++, iterTotal++) {
			if (verbose) {
				System.out.println(iterTotal);
				System.out.println(this);
			}
			for (int m = 0; m < M; m++) {
				for (int n = 0; n < w[m].length; n++) {
					// sampling z
					int k, kold = -1;
					int t = w[m][n];
					// 2026: rows of the arrays (see class comment); nmk[m] is
					// read after spawnTopic, which may reallocate it
					int[] nmkm = nmk[m], nwkt = nwk[t];
					if (inited) {
						k = z[m][n];
						// decrement
						nmkm[k]--;
						nwkt[k]--;
						nk[k]--;
						kold = k;
					}
					// compute weights
					double psum = 0;
					// (37)
					for (int kk = 0; kk < K; kk++) {
						k = kactive[kk];
						pp[kk] = (nmkm[k] + alpha * tau[k]) * //
								(nwkt[k] + beta) / (nk[k] + V * beta);
						psum += pp[kk];
					}
					// likelihood of new component
					if (!fixedK) {
						// pp[K] = alpha * tau.get(K) / V;
						pp[K] = alpha * tauNew / V; // 2026 fix
						psum += pp[K];
					}
					double u = rand.nextDouble();
					u *= psum;
					psum = 0;
					int kk = 0;
					for (; kk < K + 1; kk++) {
						psum += pp[kk];
						if (u <= psum) {
							break;
						}
					}
					// reassign and increment
					if (kk < K) {
						k = kactive[kk];
						z[m][n] = k;
						nmkm[k]++;
						nwkt[k]++;
						nk[k]++;
					} else {
						assert (!fixedK);
						z[m][n] = spawnTopic(m, t);
						births++;
						setSerial(z[m][n]);
						// updateTau();
						// 2026 fix: stick-breaking of the new-topic mass
						// instead of resampling all of tau, which costs a
						// pass over all tokens per new topic (Teh+06)
						double b = samp.randBeta(1, gamma);
						tau[z[m][n]] = b * tauNew;
						tauNew *= 1 - b;
						if (verbose)
							System.out.println("K = " + K);
					}
					// empty topic?
					// 2026 fix: with fixed K, topics stay even if empty
					if (inited && !fixedK && nk[kold] == 0) {
						// remove the object not the index
						removeActive(kold);
						kgaps.add(kold);
						assert (topicSum(kold) == 0 && nk[kold] == 0
								&& nmk[m][kold] == 0);
						K--;
						deaths++;
						if (verbose)
							System.out.println("K = " + K);
						// updateTau();
						// 2026 fix: the weight returns to the new-topic mass
						tauNew += tau[kold];
						tau[kold] = 0.;
					}
				} // n
			} // m
			if (vis != null) {
				vis.setTopics(topicRows());
			}
			if (!fixedK) {
				updateTau();
			}
			// if (iter > 10 && !fixedHyper) {
			// 2026 fix: cumulative count; with fixed K, there are no tables
			// for alpha and gamma (T = 0 made the gamma shape of alpha
			// negative and alpha 0), so only beta is estimated
			if (iterTotal >= 10 && !fixedHyper) {
				updateHyper();
			}
		} // i
	}

	/**
	 * query Gibbs sampler. This assumes the standard LDA model as we know the
	 * dimensionality from the training set, therefore topics need to be pruned.
	 * 
	 * @param niter
	 *            number of Gibbs iterations
	 */
	public void runq(int niter) {
		for (int qiter = 0; qiter < niter; qiter++) {
			for (int m = 0; m < nmkq.length; m++) {
				for (int n = 0; n < wq[m].length; n++) {
					// decrement
					int k = zq[m][n];
					int t = wq[m][n];
					nmkq[m][k]--;
					// compute weights
					double psum = 0;
					for (int kk = 0; kk < K; kk++) {
						// pp[kk] = (nmkq[m][kk] + alpha) * phi[kk][t];
						pp[kk] = (nmkq[m][kk] + alpha * tauq[kk]) * phi[kk][t];
						psum += pp[kk];
					}
					// sample
					double u = rand.nextDouble() * psum;
					psum = 0;
					int kk = 0;
					for (; kk < K; kk++) {
						psum += pp[kk];
						if (u <= psum) {
							break;
						}
					}
					// reassign and increment
					zq[m][n] = kk;
					nmkq[m][kk]++;
				} // n
			} // m
		} // i
	}

	/**
	 * adds a topic to the list of active topics, either by reusing an existing
	 * inactive index (gap) or increasing the count arrays. NB: Within this
	 * method, the state is inconsistent.
	 * 
	 * @param m
	 *            current document
	 * @param t
	 *            current term
	 * @return index of topic spawned
	 */
	private int spawnTopic(int m, int t) {
		int k;
		if (kgaps.size() > 0) {
			// reuse gap
			// k = kgaps.remove(kgaps.size() - 1);
			k = kgaps.first();
			kgaps.remove(k);
			addActive(k);
			nmk[m][k] = 1;
			nwk[t][k] = 1;
			nk[k] = 1;
		} else {
			// add element to count arrays
			k = K;
			// 2026: a new id in the arrays (Kids == K without gaps)
			ensureIds(K + 1);
			Kids++;
			addActive(K);
			nmk[m][K] = 1;
			nwk[t][K] = 1;
			nk[K] = 1;
			tau[K] = 0.;
		}
		K++;
		if (pp.length <= K) {
			pp = new double[K + ppstep];
		}
		return k;
	}

	/**
	 * reorders topics such that no gaps exist in the count arrays and topics
	 * are ordered with their counts descending. Removes any gap dimensions.
	 */
	public void packTopics() {
		// sort topics by size
		// 2026: the same order as the original sort of the boxed list nk
		List<Integer> nkl = new ArrayList<Integer>();
		for (int k = 0; k < Kids; k++) {
			nkl.add(nk[k]);
		}
		int[] knew2k = IndexQuickSort.sort(nkl);
		IndexQuickSort.reverse(knew2k);
		// reorder and weed out empty count arrays
		// 2026: arrays permuted directly (new id i = old id knew2k[i]); the
		// gaps (empty topics) sort to the end and are cleared. tau was not
		// reordered with the counts in the original (2026 fix), serial and
		// tables (2026, B2) are reordered with them.
		int Knew = Kids - kgaps.size();
		nk = permute(nk, knew2k, Knew);
		tau = permute(tau, knew2k, Knew);
		serial = permute(serial, knew2k, Knew);
		if (tables.length >= Kids) {
			tables = permute(tables, knew2k, Knew);
		}
		for (int m = 0; m < M; m++) {
			nmk[m] = permute(nmk[m], knew2k, Knew);
		}
		for (int t = 0; t < V; t++) {
			nwk[t] = permute(nwk[t], knew2k, Knew);
		}
		Kids = Knew;
		// any new topics will be appended
		kgaps.clear();
		int[] k2knew = IndexQuickSort.inverse(knew2k);
		// rewrite topic labels
		for (int i = 0; i < K; i++) {
			kactive[i] = k2knew[kactive[i]];
		}
		for (int m = 0; m < M; m++) {
			for (int n = 0; n < w[m].length; n++) {
				z[m][n] = k2knew[z[m][n]];
			}
		}
	}

	/**
	 * @return a copy of x (same length) with x'[i] = x[order[i]] for i &lt; n
	 *         and 0 above (2026)
	 */
	private static int[] permute(int[] x, int[] order, int n) {
		int[] y = new int[x.length];
		for (int i = 0; i < n; i++) {
			y[i] = x[order[i]];
		}
		return y;
	}

	private static double[] permute(double[] x, int[] order, int n) {
		double[] y = new double[x.length];
		for (int i = 0; i < n; i++) {
			y[i] = x[order[i]];
		}
		return y;
	}

	// ////////////// 2026: arrays by topic id ////////////////

	/**
	 * makes room for n topic ids in all arrays by topic id, doubling the
	 * capacity; new entries are 0 (serial -1)
	 */
	private void ensureIds(int n) {
		if (n <= cap) {
			return;
		}
		int c = Math.max(n, 2 * cap);
		for (int m = 0; m < M; m++) {
			nmk[m] = java.util.Arrays.copyOf(nmk[m], c);
		}
		for (int t = 0; t < V; t++) {
			nwk[t] = java.util.Arrays.copyOf(nwk[t], c);
		}
		nk = java.util.Arrays.copyOf(nk, c);
		tau = java.util.Arrays.copyOf(tau, c);
		kactive = java.util.Arrays.copyOf(kactive, c);
		cap = c;
	}

	/**
	 * appends topic id k to the active topics (List.add)
	 */
	private void addActive(int k) {
		if (K >= kactive.length) {
			kactive = java.util.Arrays.copyOf(kactive, 2 * kactive.length);
		}
		kactive[K] = k;
	}

	/**
	 * removes topic id k from the active topics, keeping the order of the
	 * others (List.remove(Object)); K is decremented by the caller
	 */
	private void removeActive(int k) {
		for (int kk = 0; kk < K; kk++) {
			if (kactive[kk] == k) {
				System.arraycopy(kactive, kk + 1, kactive, kk, K - kk - 1);
				return;
			}
		}
	}

	/**
	 * @return n_k summed over the terms (for assertions)
	 */
	private int topicSum(int k) {
		int s = 0;
		for (int t = 0; t < V; t++) {
			s += nwk[t][k];
		}
		return s;
	}

	/**
	 * @return topic-major copy of the topic-term counts of all topic ids,
	 *         nkt[k][t] as in the original
	 */
	private int[][] topicRows() {
		int[][] nkt = new int[Kids][V];
		for (int t = 0; t < V; t++) {
			for (int k = 0; k < Kids; k++) {
				nkt[k][t] = nwk[t][k];
			}
		}
		return nkt;
	}

	/**
	 * prune topics and update tau, the root DP mixture weights.
	 */
	private void updateTau() {
		// (40) sample mk
		double[] mk = new double[K + 1];
		// TODO: average multi-sample?
		for (int kk = 0; kk < K; kk++) {
			int k = kactive[kk];
			for (int m = 0; m < M; m++) {
				if (nmk[m][k] > 1) {
					// number of tables a CRP(alpha tau) produces for nmk items
					mk[kk] += samp.randAntoniak(alpha * tau[k], //
							nmk[m][k]);
				} else {
					mk[kk] += nmk[m][k];
				}
			}
		}
		// number of tables
		T = Vectors.sum(mk);
		// 2026 (B2): table counts by topic id; split-merge moves on (z, m)
		if (tables.length < Kids) {
			tables = new double[Kids];
		}
		for (int kk = 0; kk < K; kk++) {
			tables[kactive[kk]] = mk[kk];
		}
		if (splitMerge > 0 && inited && iterTotal >= splitMergeFrom) {
			for (int r = 0; r < splitMerge; r++) {
				splitMerge();
			}
			mk = new double[K + 1];
			for (int kk = 0; kk < K; kk++) {
				mk[kk] = tables[kactive[kk]];
			}
			T = Vectors.sum(mk);
		}
		mk[K] = gamma;
		// (36) sample tau
		double[] tt = samp.randDir(mk);
		for (int kk = 0; kk < K; kk++) {
			int k = kactive[kk];
			tau[k] = tt[kk];
		}
		// tau.set(K, tt[K]);
		tauNew = tt[K]; // 2026 fix
	}

	// ////////////// 2026 (ROAD B2): split-merge moves ////////////////

	/**
	 * One split-merge proposal for the HDP at the level of the tables of the
	 * Chinese restaurant franchise (restricted Gibbs, Jain and Neal 2004; on
	 * tables as in Wang and Blei 2012). The move is a Metropolis-Hastings step
	 * on the topic assignments z and an explicit seating s of the tokens of
	 * the topics involved, with the root weights tau integrated out. It runs
	 * between sampling the tables given (z, tau) and sampling tau given the
	 * tables. The target is the franchise:
	 * 
	 * <pre>
	 * p(z, s) = prod_m [alpha^T_m Gamma(alpha) / Gamma(alpha + n_m)
	 *                   prod_(tables of m) Gamma(size)]
	 *         * gamma^K Gamma(gamma) / Gamma(gamma + T) prod_k Gamma(m_k)
	 *         * prod_k Delta(n_k. + beta) / Delta(beta).
	 * </pre>
	 * 
	 * A split or merge moves whole tables between topics, so the seating, the
	 * document factors and T stay the same; only the root factor (the table
	 * counts m_k) and the topic factors change.
	 * <p>
	 * Two tokens i and j are drawn uniformly, and the tokens of their topics
	 * are seated by a CRP(alpha tau_k) per document (the conditional of the
	 * seating given z and tau, which also redraws the table counts of these
	 * topics). If i and j share a topic but not a table, the topic is split:
	 * the tables of i and j start the two new topics, and the other tables
	 * are allocated to them one by one in random order, with probabilities
	 * from the tables allocated so far (sequential allocation, Dahl 2005;
	 * optionally followed by launchScans restricted Gibbs scans, Jain and Neal
	 * 2004). If they have different topics, the topics are merged, and the
	 * proposal probability is that of the allocation producing the current two
	 * topics. After an accepted move, tau is resampled.
	 */
	private void splitMerge() {
		int i = samp.randUniform(woff[M]), j = samp.randUniform(woff[M]);
		if (i == j) {
			return;
		}
		int mi = doc(i), ni = i - woff[mi], mj = doc(j), nj = j - woff[mj];
		int ki = z[mi][ni], kj = z[mj][nj];
		boolean split = ki == kj;
		// seat the tokens of the topics involved
		List<int[]> tabTok = new ArrayList<int[]>();
		List<Integer> tabDoc = new ArrayList<Integer>();
		List<Integer> tabTopic = new ArrayList<Integer>();
		int tabI = -1, tabJ = -1;
		int[] seat = new int[0];
		for (int k : split ? new int[] { ki } : new int[] { ki, kj }) {
			double a = alpha * tau[k];
			int mk = 0;
			for (int m = 0; m < M; m++) {
				int nm = nmk[m][k];
				if (nm == 0) {
					continue;
				}
				if (seat.length < w[m].length) {
					seat = new int[w[m].length];
				}
				// table sizes of this document
				int[] size = new int[nm];
				int ntab = 0, seated = 0;
				for (int n = 0; n < w[m].length; n++) {
					if (z[m][n] != k) {
						continue;
					}
					double u = rand.nextDouble() * (seated + a);
					int t = ntab;
					if (u >= a) {
						u -= a;
						for (t = 0; t < ntab - 1 && u >= size[t]; t++) {
							u -= size[t];
						}
					}
					if (t == ntab) {
						ntab++;
					}
					size[t]++;
					seat[n] = t;
					seated++;
				}
				int base = tabTok.size();
				int[] fill = new int[ntab];
				for (int t = 0; t < ntab; t++) {
					tabTok.add(new int[size[t]]);
					tabDoc.add(m);
					tabTopic.add(k);
				}
				for (int n = 0; n < w[m].length; n++) {
					if (z[m][n] != k) {
						continue;
					}
					int t = seat[n];
					tabTok.get(base + t)[fill[t]++] = n;
					if (m == mi && n == ni) {
						tabI = base + t;
					}
					if (m == mj && n == nj) {
						tabJ = base + t;
					}
				}
				mk += ntab;
			}
			T += mk - tables[k];
			tables[k] = mk;
		}
		if (tabI == tabJ) {
			// same table: nothing to split
			return;
		}
		if (split) {
			splitsProposed++;
		} else {
			mergesProposed++;
		}
		// other tables in random order
		int size = tabTok.size() - 2;
		int[] units = new int[size];
		for (int t = 0, u = 0; t < tabTok.size(); t++) {
			if (t != tabI && t != tabJ) {
				units[u++] = t;
			}
		}
		for (int u = size - 1; u > 0; u--) {
			int r = samp.randUniform(u + 1);
			int x = units[u];
			units[u] = units[r];
			units[r] = x;
		}
		// sequential allocation of the tables (Dahl 2005), c = 0: with i,
		// c = 1: with j; with launchScans > 0, this is the launch state for
		// restricted Gibbs scans (Jain and Neal 2004), and the last scan is the
		// proposal. The proposal samples the split (split) or scores the
		// current allocation (merge).
		int[][] ct = new int[2][V];
		int[] cn = new int[2], mc = new int[2];
		int[] alloc = new int[size];
		addTable(ct, cn, mc, 0, tabDoc.get(tabI), tabTok.get(tabI), 1);
		addTable(ct, cn, mc, 1, tabDoc.get(tabJ), tabTok.get(tabJ), 1);
		double logq = 0;
		for (int scan = -1; scan < launchScans; scan++) {
			boolean last = scan == launchScans - 1;
			for (int u = 0; u < size; u++) {
				int m = tabDoc.get(units[u]);
				int[] tok = tabTok.get(units[u]);
				if (scan >= 0) {
					addTable(ct, cn, mc, alloc[u], m, tok, -1);
				}
				double l0 = log(mc[0]) + logPredictive(ct[0], cn[0], m, tok);
				double l1 = log(mc[1]) + logPredictive(ct[1], cn[1], m, tok);
				// log p0 and log p1, normalised
				double lmax = Math.max(l0, l1);
				double lz = lmax
						+ log(Math.exp(l0 - lmax) + Math.exp(l1 - lmax));
				int c;
				if (last && !split) {
					c = tabTopic.get(units[u]) == ki ? 0 : 1;
				} else {
					c = rand.nextDouble() < Math.exp(l0 - lz) ? 0 : 1;
				}
				if (last) {
					logq += (c == 0 ? l0 : l1) - lz;
				}
				alloc[u] = c;
				addTable(ct, cn, mc, c, m, tok, 1);
			}
		}
		// log [p(split) q(merge | split) / p(merged) q(split | merged)]
		double r = log(gamma) + Gamma.lgamma(mc[0]) + Gamma.lgamma(mc[1])
				- Gamma.lgamma(mc[0] + mc[1]);
		double lgb = Gamma.lgamma(beta), lgvb = Gamma.lgamma(V * beta);
		for (int t = 0; t < V; t++) {
			int a = ct[0][t], b = ct[1][t];
			if (a > 0 && b > 0) {
				r += Gamma.lgamma(a + beta) + Gamma.lgamma(b + beta)
						- Gamma.lgamma(a + b + beta) - lgb;
			}
		}
		r += lgvb - Gamma.lgamma(cn[0] + V * beta)
				- Gamma.lgamma(cn[1] + V * beta)
				+ Gamma.lgamma(cn[0] + cn[1] + V * beta);
		r -= logq;
		double logA = split ? r : -r;
		if (logA < 0 && rand.nextDouble() >= Math.exp(logA)) {
			return;
		}
		if (split) {
			splitsAccepted++;
			int k1 = newTopic();
			moveTable(tabDoc.get(tabJ), tabTok.get(tabJ), ki, k1);
			for (int u = 0; u < size; u++) {
				if (alloc[u] == 1) {
					moveTable(tabDoc.get(units[u]), tabTok.get(units[u]), ki,
							k1);
				}
			}
			tables[ki] = mc[0];
			tables[k1] = mc[1];
		} else {
			mergesAccepted++;
			moveTable(tabDoc.get(tabJ), tabTok.get(tabJ), kj, ki);
			for (int u = 0; u < size; u++) {
				if (alloc[u] == 1) {
					moveTable(tabDoc.get(units[u]), tabTok.get(units[u]), kj,
							ki);
				}
			}
			removeActive(kj);
			kgaps.add(kj);
			K--;
			tau[kj] = 0.;
			tables[ki] = mc[0] + mc[1];
			tables[kj] = 0;
		}
		sampleTau();
	}

	/**
	 * adds (sign 1) or removes (sign -1) the tokens of a table to or from
	 * the counts of side c of a split-merge proposal
	 */
	private void addTable(int[][] ct, int[] cn, int[] mc, int c, int m,
			int[] tok, int sign) {
		for (int n : tok) {
			ct[c][w[m][n]] += sign;
		}
		cn[c] += sign * tok.length;
		mc[c] += sign;
	}

	/**
	 * log probability of the tokens of a table given the topic counts (the
	 * Dirichlet-multinomial predictive, token by token)
	 */
	private double logPredictive(int[] ct, int cn, int m, int[] tok) {
		double l = 0;
		for (int x = 0; x < tok.length; x++) {
			int t = w[m][tok[x]];
			l += log((ct[t] + beta) / (cn + x + V * beta));
			ct[t]++;
		}
		for (int n : tok) {
			ct[w[m][n]]--;
		}
		return l;
	}

	private void moveTable(int m, int[] tok, int from, int to) {
		for (int n : tok) {
			moveToken(m, n, from, to);
		}
	}

	/**
	 * samples tau ~ Dir(m_1, ..., m_K, gamma) from the table counts by topic
	 * id (2026, B2: the second half of updateTau, also after a split or
	 * merge)
	 */
	private void sampleTau() {
		double[] mk = new double[K + 1];
		for (int kk = 0; kk < K; kk++) {
			mk[kk] = tables[kactive[kk]];
		}
		mk[K] = gamma;
		double[] tt = samp.randDir(mk);
		for (int kk = 0; kk < K; kk++) {
			tau[kactive[kk]] = tt[kk];
		}
		tauNew = tt[K];
	}

	/**
	 * @return document of the token with global index i
	 */
	private int doc(int i) {
		int lo = 0, hi = M;
		// largest m with woff[m] <= i
		while (hi - lo > 1) {
			int mid = (lo + hi) >>> 1;
			if (woff[mid] <= i) {
				lo = mid;
			} else {
				hi = mid;
			}
		}
		return lo;
	}

	/**
	 * activates an empty topic (a gap or a new id) without tokens
	 */
	private int newTopic() {
		int k;
		if (kgaps.size() > 0) {
			k = kgaps.first();
			kgaps.remove(k);
		} else {
			k = Kids;
			ensureIds(Kids + 1);
			Kids++;
			tau[k] = 0.;
		}
		addActive(k);
		K++;
		if (pp.length <= K) {
			pp = new double[K + ppstep];
		}
		if (tables.length < Kids) {
			tables = java.util.Arrays.copyOf(tables, Kids);
		}
		setSerial(k);
		splitBorn.set(serials - 1);
		return k;
	}

	private void moveToken(int m, int n, int from, int to) {
		int t = w[m][n];
		z[m][n] = to;
		nmk[m][from]--;
		nmk[m][to]++;
		nwk[t][from]--;
		nwk[t][to]++;
		nk[from]--;
		nk[to]++;
	}

	private void setSerial(int k) {
		if (serial.length <= k) {
			int n = serial.length;
			serial = java.util.Arrays.copyOf(serial, Math.max(k + 1, 2 * n));
			java.util.Arrays.fill(serial, n, serial.length, -1);
		}
		serial[k] = serials++;
	}

	/**
	 * update scalar DP hyperparameters alpha, gamma and Dirichlet
	 * hyperparameter beta. Assumes that T is updated (by updateTau).
	 */
	private void updateHyper() {
		// 2026 fix: no tables with fixed K
		for (int r = 0; r < (fixedK ? 0 : R); r++) {
			// gamma: root level (Escobar+West95) with n = T
			// (14)
			double eta = samp.randBeta(gamma + 1, T);
			double bloge = bgamma - log(eta);
			// (13')
			double pie = 1. / (1. + (T * bloge / (agamma + K - 1)));
			// (13)
			int u = samp.randBernoulli(pie);
			gamma = samp.randGamma(agamma + K - 1 + u, 1. / bloge);

			// alpha: document level (Teh+06)
			double qs = 0;
			double qw = 0;
			for (int m = 0; m < M; m++) {
				// (49) (corrected)
				qs += samp.randBernoulli(w[m].length / (w[m].length + alpha));
				// (48)
				qw += log(samp.randBeta(alpha + 1, w[m].length));
			}
			// (47)
			alpha = samp.randGamma(aalpha + T - qs, 1. / (balpha - qw));
		}
		// int[] ak = (int[]) ArrayUtils.asPrimitiveArray(nk);
		// int[][] akt = new int[K][V];
		// for (int k = 0; k < K; k++) {
		// akt[k] = nkt.get(k);
		// }
		// 2026 fix: the active topics; the original took the first K ids,
		// which include gaps (empty topics) and miss active topics above K
		int[] ak = new int[K];
		for (int kk = 0; kk < K; kk++) {
			ak[kk] = nk[kactive[kk]];
		}
		if (fixedBeta) {
			return;
		}
		if (betaHistogram) {
			// 2026: the estimator from the histogram of the counts (see
			// betaHistogram)
			int max = 0;
			for (int kk = 0; kk < K; kk++) {
				max = Math.max(max, ak[kk]);
			}
			long[] hist = new long[max + 1];
			for (int t = 0; t < V; t++) {
				int[] nt = nwk[t];
				for (int kk = 0; kk < K; kk++) {
					hist[nt[kactive[kk]]]++;
				}
			}
			beta = DirichletEstimation.estimateAlphaMapHist(hist, ak, V, beta,
					abeta, bbeta);
			return;
		}
		// 2026: topic-major copy of the term-major counts (same values and
		// order for the estimator)
		int[][] akt = new int[K][V];
		for (int t = 0; t < V; t++) {
			int[] nt = nwk[t];
			for (int kk = 0; kk < K; kk++) {
				akt[kk][t] = nt[kactive[kk]];
			}
		}
		beta = DirichletEstimation
				.estimateAlphaMap(akt, ak, beta, abeta, bbeta);
	}

	/**
	 * @return the perplexity of the last query sample.
	 */
	public double ppx() {
		// TODO: this uses LDA's perplexity --> add hyperparameters and DP stuff
		double loglik = 0;
		// compute thetaq
		double[][] thetaq = new double[Mq][K];
		for (int m = 0; m < Mq; m++) {
			for (int k = 0; k < K; k++) {
				// thetaq[m][k] = (nmkq[m][k] + alpha)
				// / (wq[m].length + K * alpha);
				// 2026 fix: prior alpha tau_k as in runq()
				thetaq[m][k] = (nmkq[m][k] + alpha * tauq[k])
						/ (wq[m].length + alpha);
			}
		}
		// compute ppx
		for (int m = 0; m < Mq; m++) {
			for (int n = 0; n < wq[m].length; n++) {
				double sum = 0;
				for (int k = 0; k < K; k++) {
					sum += thetaq[m][k] * phi[k][wq[m][n]];
				}
				loglik += Math.log(sum);
			}
		}
		return Math.exp(-loglik / Wq);
	}

	// ////////////// accessors (added for lda-simple runner) ////////////////

	/**
	 * @return number of topics
	 */
	public int getK() {
		return K;
	}

	/**
	 * @return topic-term distributions phi[kk][t] = (n_kt + beta) / (n_k + V
	 *         beta) for the active topics k = kactive[kk], estimated from the
	 *         current state of the Markov chain (non-destructive: does not
	 *         reorder topics, so sampling can continue afterwards)
	 */
	public double[][] getPhi() {
		double[][] p = new double[K][V];
		for (int kk = 0; kk < K; kk++) {
			int k = kactive[kk];
			for (int t = 0; t < V; t++) {
				p[kk][t] = (nwk[t][k] + beta) / (nk[k] + beta * V);
			}
		}
		return p;
	}

	/**
	 * @return token counts n_k of the active topics, in the order of getPhi()
	 */
	public int[] getTopicCounts() {
		int[] c = new int[K];
		for (int kk = 0; kk < K; kk++) {
			c[kk] = nk[kactive[kk]];
		}
		return c;
	}

	/**
	 * @return serial numbers of the active topics, in the order of getPhi():
	 *         a topic keeps its number while it lives (2026, B2)
	 */
	public int[] getTopicSerials() {
		int[] c = new int[K];
		for (int kk = 0; kk < K; kk++) {
			c[kk] = serial[kactive[kk]];
		}
		return c;
	}

	/**
	 * @return whether the topic with this serial number was created by a
	 *         split (2026, B2)
	 */
	public boolean isSplitBorn(int serial) {
		return splitBorn.get(serial);
	}

	/**
	 * @return total number of tables T of the last update of tau
	 */
	public double getTables() {
		return T;
	}

	/**
	 * @return alpha, beta, gamma
	 */
	public double[] getHyper() {
		return new double[] { alpha, beta, gamma };
	}

	/**
	 * sets the Gamma hyperprior (shape, rate) of gamma; 2011: (5, 0.1), mean
	 * 50 (2026, B2)
	 */
	public void setGammaPrior(double shape, double rate) {
		agamma = shape;
		bgamma = rate;
	}

	/**
	 * sets the Gamma hyperprior (shape, rate) of alpha; 2011: (5, 0.1), mean
	 * 50 (2026)
	 */
	public void setAlphaPrior(double shape, double rate) {
		aalpha = shape;
		balpha = rate;
	}

	/**
	 * sets the Gamma hyperprior (shape, rate) of beta, whose MAP estimate is
	 * used; 2011: (0.1, 0.1), whose shape below 1 pulls the estimate towards 0
	 * (2026)
	 */
	public void setBetaPrior(double shape, double rate) {
		abeta = shape;
		bbeta = rate;
	}

	/**
	 * @param fixed
	 *            whether to keep beta fixed while alpha and gamma are sampled
	 *            (2026 default: true; false: the 2011 estimate, see
	 *            fixedBeta)
	 */
	public void setFixedBeta(boolean fixed) {
		fixedBeta = fixed;
	}

	/**
	 * @param fixed
	 *            whether to keep alpha, beta and gamma fixed
	 */
	public void setFixedHyper(boolean fixed) {
		fixedHyper = fixed;
	}

		// ////////////// output routines ////////////////

	/**
	 * assemble a string of overview information.
	 */
	@Override
	public String toString() {
		return String.format("ILDA: M = %d, K = %d, V = %d, "
				+ "alpha = %2.5f, beta = %2.5f, gamma = %2.5f", //
				M, K, V, alpha, beta, gamma);
	}
}
