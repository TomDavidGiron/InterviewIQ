---
topic: ml
tags: ml, statistics, data analytics, python
---
# Machine Learning Fundamentals

## Supervised, unsupervised and reinforcement learning
Supervised learning trains on labelled examples, inputs paired with the correct output: classification predicts a category (spam or not) and regression predicts a number (house price). Unsupervised learning finds structure in unlabelled data: clustering (k-means), dimensionality reduction (PCA) and anomaly detection. Self-supervised learning creates labels from the data itself, for example predicting the next word, and is how large language models are pre-trained. Reinforcement learning trains an agent to take actions that maximize a reward through trial and error.
A strong answer gives a concrete example of each and says which kind of data each needs.

## Bias-variance trade-off
A model's error on new data comes from bias, variance and irreducible noise. High bias means the model is too simple to capture the pattern (underfitting): it does badly on both training and validation data. High variance means it is too sensitive to the particular training set (overfitting): it does very well on training data but worse on validation data. Making a model more complex lowers bias but raises variance.
To diagnose, compare training and validation error, or plot learning curves. Fix high bias with a more expressive model or better features; fix high variance with more data, regularization, simpler models or ensembling.

## Overfitting and how to prevent it
Overfitting means the model learned noise and details specific to the training data instead of the general pattern, so it fails on new data. Signs: training accuracy far above validation accuracy, or validation loss rising while training loss keeps falling. Remedies: collect more data or use data augmentation, add regularization (L1, L2, dropout), reduce model complexity, use early stopping on a validation set, select fewer features, and use cross-validation to choose hyperparameters.
A strong answer stresses that the final evaluation must use a test set that was never used for any tuning decision.

## Regularization: L1 and L2
Regularization adds a penalty on the size of the model's weights to the loss, discouraging overly complex models. L2 (ridge, weight decay) adds the sum of squared weights: it shrinks all weights smoothly towards zero but rarely to exactly zero, and handles correlated features well. L1 (lasso) adds the sum of absolute weights: it pushes many weights to exactly zero, so it also performs feature selection. Elastic net combines both. The strength (lambda or alpha) is a hyperparameter chosen with validation data; features should be scaled first so the penalty treats them equally.
In neural networks, dropout and early stopping are other forms of regularization.

## Train, validation and test splits
Data is split so the model is judged on examples it has never seen. The training set fits the parameters, the validation set guides choices (hyperparameters, features, early stopping), and the test set is used once at the end for an unbiased estimate. For time series, split by time, training on the past and testing on the future, never randomly. For imbalanced classes, use a stratified split so each part keeps the class ratio. Make sure related rows (for example the same user) do not appear in both training and test data.
Data leakage, when information from the test data or the future leaks into training, makes results look much better than they will be in production.

## Cross-validation
K-fold cross-validation splits the data into k folds, trains k times, each time holding out a different fold for validation, and averages the scores. It uses all the data for both training and validation and shows how much the score varies, which is more reliable than a single split on small datasets. Stratified k-fold keeps class proportions in each fold; group k-fold keeps all rows of a group (such as one user) in the same fold; time-series split always validates on later data than it trains on.
Preprocessing such as scaling or feature selection must be fitted inside each fold (with a pipeline), otherwise information leaks from the validation fold.

## Classification metrics: precision, recall and F1
Accuracy is misleading on imbalanced data: a model that always predicts "not fraud" is 99% accurate if 1% is fraud. Precision is the share of predicted positives that are really positive (TP / (TP + FP)); recall is the share of real positives the model finds (TP / (TP + FN)). F1 is their harmonic mean. Which one matters depends on the cost of errors: recall for cancer screening or fraud, where a miss is expensive; precision for spam filtering, where a false alarm is expensive.
Moving the decision threshold trades precision against recall; the confusion matrix shows all four counts.

## ROC AUC and PR AUC
The ROC curve plots the true positive rate against the false positive rate for every decision threshold, and ROC AUC is the probability that the model ranks a random positive above a random negative: 0.5 is random, 1.0 is perfect. It is threshold-independent, but on very imbalanced data it can look good even when precision is poor, because the false positive rate stays low when there are many negatives. The precision-recall curve and its area (PR AUC, average precision) focus on the positive class and are more informative when positives are rare.
Calibration is a separate question: whether a predicted 0.8 really means 80% of such cases are positive.

## Regression metrics
MAE (mean absolute error) is the average size of the errors, in the target's units and robust to outliers. MSE squares errors, so large errors weigh much more; RMSE is its square root, back in the target's units. R squared is the share of variance the model explains compared to always predicting the mean: 1 is perfect, 0 is no better than the mean, and it can be negative. MAPE expresses error as a percentage but breaks when true values are near zero.
Pick the metric that matches the business cost: if large misses are especially costly, RMSE; if every unit of error costs the same, MAE.

## Linear and logistic regression
Linear regression predicts a number as a weighted sum of features plus a bias, fitted by minimizing squared error. Logistic regression predicts the probability of a class by passing that weighted sum through the sigmoid function, and is trained by minimizing log loss (cross-entropy). Both are fast, interpretable (each weight shows a feature's effect) and strong baselines, especially with many sparse features such as text. They assume a roughly linear relationship, so non-linear patterns need feature engineering such as interactions or polynomial terms.
Logistic regression is a classifier despite its name; its output is a probability you turn into a class with a threshold.

## Decision trees, random forests and gradient boosting
A decision tree splits the data on feature thresholds to make groups as pure as possible; it is easy to interpret and needs no scaling, but a deep tree overfits. A random forest trains many deep trees on bootstrap samples with random feature subsets and averages them (bagging), which reduces variance. Gradient boosting (XGBoost, LightGBM, CatBoost) builds shallow trees one after another, each fitting the errors of the ensemble so far, which reduces bias; it is usually the most accurate choice for tabular data but needs tuning (learning rate, number of trees, depth) and early stopping.
For text or very sparse data, linear models are often competitive and much simpler.

## Feature engineering and scaling
Feature engineering turns raw data into inputs the model can use: encoding categories (one-hot for few categories, target or hashing encoding for many), extracting date parts, ratios and aggregates (for example a user's purchases in the last 30 days), text features (TF-IDF, embeddings), and handling missing values (imputation plus a missing-indicator feature). Scaling (standardization or min-max) matters for distance-based models, linear models with regularization and neural networks, but not for tree-based models.
Every transformation must be fitted on training data only and applied identically at prediction time; a pipeline guarantees this and prevents training-serving skew.

## Imbalanced datasets
When one class is rare (fraud, churn, defects), a model can score high accuracy by ignoring it. Approaches: use suitable metrics (precision, recall, F1, PR AUC), tune the decision threshold, weight classes in the loss (class_weight), resample the training data (undersample the majority class or oversample the minority, for example with SMOTE) and collect more positive examples. Resample only the training data, never the validation or test data, so evaluation reflects the real distribution.
A strong answer starts from the business cost of false positives and false negatives when choosing the threshold.

## Hypothesis testing and A/B tests
An A/B test randomly splits users between a control and a variant to measure the causal effect of a change. Decide the primary metric, the minimum detectable effect and the sample size before starting (power analysis, usually 80% power at a 5% significance level). The p-value is the probability of seeing a difference at least this large if there were really no effect; it is not the probability that the variant is better. Pitfalls: stopping as soon as the result looks significant (peeking), testing many metrics without correction, novelty effects, and sample ratio mismatch, where the groups do not have the expected sizes.
A confidence interval for the difference is more informative than a p-value alone.

## Clustering and dimensionality reduction
K-means groups points into k clusters by assigning each point to the nearest centroid and moving the centroids to the mean of their points, repeating until stable. It needs k chosen in advance (elbow method, silhouette score), scaled features, and assumes roughly round clusters of similar size. DBSCAN finds clusters of any shape by density and marks outliers as noise. PCA projects data onto the directions of greatest variance, reducing dimensions while keeping most of the information, which helps with visualization, noise and speed; t-SNE and UMAP are for visualizing clusters in 2D, not for model input.
Clustering has no labels, so judge results by business usefulness as well as by metrics.
