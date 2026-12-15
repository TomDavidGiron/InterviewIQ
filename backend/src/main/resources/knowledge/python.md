---
topic: python
tags: python, django
---
# Python

## Mutable and immutable types
In Python, int, float, str, tuple, frozenset and bytes are immutable: "changing" them creates a new object. list, dict, set and most user-defined objects are mutable and can be changed in place. Variables are names bound to objects, so a = b makes both names refer to the same object, and mutating it through one name is visible through the other. Only immutable (hashable) values can be dictionary keys or set members, which is why a tuple can be a key and a list cannot.
A strong answer explains that function arguments are passed by object reference: a function can mutate a list it receives, but rebinding the parameter does not affect the caller.

## The mutable default argument trap
Default argument values are evaluated once, when the function is defined, not on each call. A mutable default such as def add(item, items=[]) therefore shares one list across every call that uses the default, so items accumulate between calls. The fix is to use None as the default and create the object inside: if items is None: items = []. The same applies to dict and set defaults and to dataclass fields, where field(default_factory=list) is required.
Interviewers use this to check that you understand when Python evaluates expressions and how mutable objects are shared.

## List, dict and set comprehensions
Comprehensions build collections from an iterable in one readable expression: [x * x for x in nums if x > 0], {k: v for k, v in pairs}, {w.lower() for w in words}. They are usually faster than an explicit loop with append and keep the variable scoped inside the comprehension. A generator expression, written with parentheses, produces values lazily one at a time instead of building a list, which saves memory: sum(x * x for x in range(10**8)) never holds all the values in memory.
Keep comprehensions short; nested ones with several conditions are clearer as a normal loop.

## Generators and iterators
An iterator is an object with __next__ that returns values one by one and raises StopIteration at the end; an iterable has __iter__ that returns an iterator. A generator function uses yield to produce values lazily: each call to next() runs the function until the next yield and pauses there, keeping its local state. Generators process large files or infinite streams with constant memory and can be chained into pipelines. yield from delegates to another generator.
A generator can be consumed only once; iterating it again yields nothing.

## Decorators
A decorator is a function that takes a function and returns a new function that usually wraps the original with extra behaviour; @decorator above a def is shorthand for func = decorator(func). Typical uses: logging, timing, caching (functools.lru_cache), access checks, retries, and registering routes in web frameworks. The wrapper should accept *args and **kwargs and use functools.wraps to keep the original function's name and docstring. Decorators that take arguments need one more level of nesting: a factory that returns the decorator.
Decorators are a good example of closures and of functions being first-class objects in Python.

## The GIL, threads and processes
CPython's Global Interpreter Lock (GIL) allows only one thread to execute Python bytecode at a time. Threads still help for I/O-bound work (network calls, file access), because the GIL is released while waiting on I/O. For CPU-bound work, threads give no speed-up; use multiprocessing or concurrent.futures.ProcessPoolExecutor, which run separate interpreters on separate cores, or libraries such as NumPy that release the GIL inside native code. asyncio handles many concurrent I/O tasks on one thread with cooperative scheduling. Python 3.13 added an experimental build without the GIL.
A strong answer matches the tool to the workload: threads or asyncio for I/O, processes for CPU.

## asyncio and async/await
asyncio runs many I/O-bound tasks concurrently on one thread using an event loop. An async def function is a coroutine; await suspends it until the awaited operation completes, letting the loop run other coroutines meanwhile. asyncio.gather runs several coroutines concurrently and waits for all of them. Everything in the call path must be async-aware: a blocking call such as time.sleep or a synchronous HTTP library freezes the whole loop, so use asyncio.sleep, async clients (aiohttp, httpx) or run blocking code in a thread with asyncio.to_thread.
Frameworks such as FastAPI are built on this model to serve many slow requests with few resources.

## Context managers and the with statement
A context manager sets something up and guarantees cleanup, even when an exception occurs: with open(path) as f: closes the file when the block ends. It implements __enter__ and __exit__, or is written as a generator with contextlib.contextmanager, putting the cleanup after the yield in a finally block. Common uses are files, locks, database transactions and connections, and temporarily changing state such as the working directory or a mock patch.
It is Python's equivalent of Java's try-with-resources.

## Python data model: dunder methods
Special ("dunder") methods let your classes work with Python's syntax and built-ins: __init__ initialises an instance, __repr__ and __str__ give text representations, __eq__ and __hash__ define equality and hashing (objects that compare equal must have equal hashes), __len__, __getitem__ and __iter__ make an object behave like a container, __enter__ and __exit__ make a context manager, and __call__ makes an instance callable. Defining __eq__ without __hash__ makes instances unhashable.
dataclasses generate __init__, __repr__ and __eq__ automatically; frozen=True makes instances immutable and hashable.

## Shallow and deep copies in Python
Assignment never copies; it binds another name to the same object. copy.copy, list(x), x[:] and dict.copy() make shallow copies: a new outer container whose elements are the same objects, so nested lists or dicts are still shared. copy.deepcopy recursively copies nested objects. A classic bug is [[0] * 3] * 3, which creates three references to one inner list, so changing one row changes all of them; use [[0] * 3 for _ in range(3)] instead.
This mirrors the shallow-versus-deep copy question in JavaScript.

## Virtual environments and dependency management
A virtual environment (python -m venv .venv) is an isolated folder with its own interpreter and installed packages, so projects with different dependency versions do not conflict, and the system Python stays clean. Dependencies are declared in requirements.txt or pyproject.toml; pinning exact versions (with a lock file from pip-tools, Poetry or uv) makes builds reproducible. In containers, install the pinned dependencies in an early layer so Docker can cache it.
A strong answer separates direct dependencies from the locked full set and mentions updating them regularly for security fixes.

## pandas DataFrames
A pandas DataFrame is a table with labelled rows (index) and named columns of possibly different types, built on NumPy arrays. Key operations: selecting with loc (by label) and iloc (by position), boolean filtering, groupby with agg for split-apply-combine summaries, merge and join for combining tables like SQL joins, pivot_table for reshaping, handling missing values with isna, fillna and dropna, and apply for custom functions. Vectorized column operations are far faster than looping over rows with iterrows.
Watch for the SettingWithCopyWarning when assigning into a filtered slice; use .loc on the original or make an explicit copy.

## NumPy and vectorization
NumPy stores numbers in contiguous typed arrays and runs operations in optimized C code, so a single expression such as a * b + c over millions of elements is orders of magnitude faster than a Python loop, which handles each element as a separate Python object. Broadcasting applies operations between arrays of different but compatible shapes without copying data, for example subtracting a row of column means from a whole matrix. Vectorized thinking also underlies pandas, scikit-learn and deep learning frameworks.
A strong answer can rewrite a loop as a vectorized expression and explain why it is faster.

## Django and the ORM
Django is a batteries-included web framework with a URL router, views, templates, an admin site, authentication, forms and an ORM. Models are Python classes mapped to tables; migrations track schema changes. QuerySets are lazy and only hit the database when evaluated. The N+1 query problem appears when looping over objects and touching a related object each time; select_related (SQL join, for foreign keys) and prefetch_related (a second query, for many-to-many and reverse relations) fix it. Django REST Framework adds serializers and API views.
Flask and FastAPI are lighter alternatives; FastAPI adds type-based validation and async support.

## Testing with pytest
pytest discovers test_ functions and uses plain assert statements, showing detailed failure messages. Fixtures provide reusable setup and teardown (a database session, a test client) and are injected by naming them as parameters; their scope controls how often they are created. @pytest.mark.parametrize runs one test with many inputs. unittest.mock and monkeypatch replace dependencies such as network calls. Coverage tools show untested code paths.
A strong answer keeps unit tests fast and isolated and separates them from slower integration tests that use a real database.
