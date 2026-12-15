---
topic: deep learning
tags: deep learning, ml, nlp, computer vision, recommender systems
---
# Deep Learning, NLP and Recommender Systems

## Neural networks and backpropagation
A feed-forward neural network is made of layers of neurons; each computes a weighted sum of its inputs plus a bias and applies a non-linear activation function. Without non-linearities, stacked layers would collapse into one linear model. Training repeats a forward pass that computes predictions and a loss, and a backward pass (backpropagation) that uses the chain rule to compute the gradient of the loss with respect to every weight, layer by layer from the output back to the input. An optimizer then updates the weights in the direction that reduces the loss.
A strong answer can explain the role of the loss function, the gradient and the learning rate in one update step.

## Activation functions
Activation functions add non-linearity. Sigmoid squashes values into 0 to 1 and suits binary output probabilities, but saturates at the ends, so gradients vanish in deep networks. Tanh is centred at zero but saturates too. ReLU (max(0, x)) is cheap and does not saturate for positive inputs, which made deep networks trainable, but neurons can "die" when they only receive negative inputs; Leaky ReLU and GELU avoid that. Softmax turns a vector of scores into probabilities that sum to 1 for multi-class outputs.
Typical choice: ReLU or GELU in hidden layers, sigmoid or softmax at the output depending on the task.

## Gradient descent, learning rate and optimizers
Gradient descent updates weights by subtracting the gradient times the learning rate. Mini-batch stochastic gradient descent (SGD) estimates the gradient on small batches, which is faster and adds noise that helps generalization. Too high a learning rate makes the loss diverge or jump around; too low makes training slow or stuck. Momentum accumulates past gradients to move faster through flat regions; Adam adapts a separate learning rate per parameter from running averages of gradients and squared gradients and works well with little tuning, while SGD with momentum sometimes generalizes better. Learning-rate schedules (warm-up, cosine decay) help both.
A strong answer explains how to tell from the loss curve that the learning rate is wrong.

## Vanishing and exploding gradients
In deep networks, gradients are multiplied through many layers during backpropagation. If the factors are mostly below 1, gradients shrink towards zero and early layers stop learning (vanishing); if above 1, they grow until training becomes unstable (exploding). Remedies: ReLU-family activations, careful weight initialization (Xavier or He), batch or layer normalization, residual (skip) connections as in ResNet and transformers, gradient clipping for exploding gradients, and gated architectures (LSTM, GRU) for recurrent networks.
Residual connections let the gradient flow directly through the identity path, which is why very deep networks became trainable.

## Dropout and batch normalization
Dropout randomly sets a fraction of activations to zero during training, so the network cannot rely on any single neuron and learns redundant features; it acts like training an ensemble of smaller networks and reduces overfitting. At inference time dropout is turned off (outputs are scaled to compensate). Batch normalization normalizes each layer's inputs over the mini-batch and then rescales them with learned parameters; it stabilizes and speeds up training and allows higher learning rates. Layer normalization normalizes over the features of each example instead, which suits transformers and small batches.
Remember to switch the model to evaluation mode (model.eval() in PyTorch) so both behave correctly at inference.

## Convolutional neural networks
CNNs are designed for grid data such as images. A convolutional layer slides small learned filters over the input, so the same weights detect a pattern (edge, texture) anywhere in the image: far fewer parameters than a fully connected layer, and translation-invariant features. Pooling layers downsample. Stacked layers build a hierarchy from edges to shapes to objects. In practice, computer vision starts from a model pre-trained on a large dataset such as ImageNet and fine-tunes it (transfer learning), together with data augmentation (flips, crops, color changes).
Vision transformers, which split images into patches, now compete with CNNs on large datasets.

## Recurrent networks, attention and transformers
Recurrent networks (RNN, LSTM, GRU) process a sequence one step at a time with a hidden state, which makes them slow to train and weak at long-range dependencies. Attention lets every position look directly at every other position and weigh how relevant each is. The transformer is built entirely on self-attention: queries, keys and values are computed for each token, attention weights come from the softmax of query-key dot products, and several heads attend in parallel. Positional encodings add word order. Transformers process all tokens in parallel, which scales to huge datasets, at a cost that grows quadratically with sequence length.
Encoder models (BERT) suit understanding tasks; decoder models (GPT) generate text one token at a time.

## Word embeddings and text representations
An embedding maps a word, sentence or item to a dense vector so that similar meanings are close together. Bag-of-words and TF-IDF represent text as sparse word counts, which ignore word order and synonyms but are strong, fast baselines. Word2Vec and GloVe learn one static vector per word from co-occurrence, so "bank" has the same vector in every sentence. Contextual embeddings from transformers (BERT, sentence-transformers, OpenAI embedding models) depend on the surrounding words. Sentence embeddings with cosine similarity power semantic search, clustering and retrieval-augmented generation.
A strong answer chooses between sparse and dense representations based on data size, latency and whether exact keyword matches matter.

## Fine-tuning and transfer learning
Transfer learning starts from a model pre-trained on a large general dataset and adapts it to a specific task with much less data. Options, from cheapest to most expensive: use the frozen model as a feature extractor and train a small head on top; fine-tune only the last layers; fine-tune the whole model with a small learning rate; or, for large language models, parameter-efficient methods such as LoRA that train small extra matrices. For LLMs, prompting and retrieval-augmented generation are often tried before fine-tuning, because they need no training and keep knowledge easy to update.
Watch for overfitting on small datasets and for catastrophic forgetting of general skills.

## Recommender systems: collaborative and content-based filtering
Content-based filtering recommends items similar to what the user liked before, using item features (genre, text, embeddings); it handles new items but tends to recommend more of the same. Collaborative filtering uses the behaviour of many users: users who liked the same items will like each other's other items. Matrix factorization learns a latent vector for each user and item so that their dot product predicts interaction. Hybrid systems combine both, and modern systems learn user and item embeddings with neural networks (two-tower models).
Implicit feedback (clicks, views, purchases) is far more plentiful than ratings, but a missing interaction does not mean dislike.

## Candidate generation and ranking
Large recommender and search systems work in stages because scoring millions of items with a heavy model per request is too slow. Candidate generation (retrieval) quickly narrows millions of items to hundreds, using approximate nearest-neighbour search over embeddings, co-occurrence, popularity and simple rules. The ranking stage then scores those candidates with a richer model, often gradient-boosted trees or a deep network using user, item and context features, trained on clicks or purchases. A final re-ranking step applies business rules, diversity and freshness, and filters items already seen.
A strong answer explains the latency budget behind the split and how each stage is evaluated.

## Ranking metrics: precision@k, recall@k, MAP and NDCG
Recommendation and search quality is judged on the top of the list. Precision@k is the share of the top k results that are relevant; recall@k is the share of all relevant items that appear in the top k. MRR (mean reciprocal rank) averages 1 divided by the rank of the first relevant result. MAP averages precision at each relevant position. NDCG (normalized discounted cumulative gain) supports graded relevance and discounts gains logarithmically by position, normalized by the ideal ordering so the result is between 0 and 1.
Offline metrics on historical data do not always predict online results, so changes are confirmed with A/B tests on business metrics.

## The cold-start problem
Cold start happens when a new user or new item has no interaction history, so collaborative filtering has nothing to learn from. For new users: ask for preferences during onboarding, use context (location, device, referral source), show popular or trending items, and adapt quickly from the first clicks. For new items: use content features and embeddings of the item's text or images, and give new items some exposure (exploration) so they can collect data. Bandit algorithms balance exploring new items with exploiting known good ones.
A strong answer covers both the new-user and new-item cases.

## Evaluating recommendations beyond accuracy
A recommender can score well on accuracy and still disappoint users. Other qualities to measure: coverage (how much of the catalogue ever gets recommended), diversity (how different the items in one list are), novelty and serendipity (whether users discover new things), and popularity bias (whether popular items crowd out the long tail). Feedback loops are a risk: the model is trained on clicks it caused, so it can reinforce its own past choices. Offline evaluation should split by time to mimic the future.
Good baselines to beat: most popular items, and items co-purchased with the user's recent items.

## MLOps: deploying and monitoring models
Putting a model in production needs more than training it. Package the model with its exact preprocessing (one pipeline, so training and serving transform data identically), version models and data, and serve them through a batch job or an online API with a latency budget. Track experiments and register models (MLflow), and automate retraining. Monitor input data drift (feature distributions shifting), prediction drift and, when labels arrive, real performance; alert on drops. Release new models gradually with shadow mode, canary releases or A/B tests, and keep a quick rollback.
Training-serving skew, where features are computed differently online than in training, is one of the most common production bugs.
