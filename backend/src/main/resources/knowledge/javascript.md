---
topic: javascript
tags: javascript, typescript, node, frontend
---
# JavaScript

## var, let and const
var is function-scoped and hoisted: the declaration moves to the top of the function and the variable is undefined until the assignment runs. let and const are block-scoped (they exist only inside the nearest { }) and are also hoisted, but sit in the temporal dead zone until their declaration line, so reading them early throws a ReferenceError instead of silently giving undefined. const forbids reassigning the binding, but the object it points to can still be mutated; use Object.freeze for shallow immutability.
A strong answer explains why let fixes the classic loop bug: each iteration of a for loop with let gets a new binding, so callbacks created in the loop capture different values, while var shares one variable across all iterations.

## Closures
A closure is a function together with the variables of the scope it was created in. An inner function keeps access to its outer function's variables even after the outer function has returned, because it holds a reference to that scope, not a copy of the values. Closures enable data privacy (module pattern, factory functions with private state), partial application and currying, memoization, and callbacks that remember context.
Pitfalls: closures keep captured variables alive, which can cause memory leaks when a long-lived callback holds a large object; and with var in a loop every closure sees the same final value.

## The event loop
JavaScript runs on a single thread with a call stack. Long operations such as timers, network requests and I/O are handled by the browser or Node.js, and their callbacks are queued. The event loop takes the next task from the task (macrotask) queue only when the call stack is empty. After every task, it drains the whole microtask queue (promise callbacks, queueMicrotask, MutationObserver) before rendering and before the next task.
That is why Promise.resolve().then(...) runs before setTimeout(..., 0), and why a long synchronous loop freezes the page: nothing else, including rendering and click handlers, can run until the stack is empty.

## Promises and async/await
A Promise represents a value that will be available later and is pending, fulfilled or rejected. then() returns a new promise, so steps can be chained, and a rejection skips ahead to the next catch(). async functions always return a promise; await pauses the function until the promise settles, without blocking the thread, and throws if it rejects, so try/catch works naturally.
Combinators: Promise.all fails fast when any promise rejects, Promise.allSettled waits for every result, Promise.race settles with the first one to settle, and Promise.any takes the first fulfilled one. A common mistake is awaiting independent calls one by one in a loop instead of starting them together and awaiting Promise.all.

## The this keyword
this is decided by how a function is called, not where it is defined. Called as obj.method(), this is obj; called as a plain function, this is undefined in strict mode (the global object in sloppy mode); called with new, this is the new object; call, apply and bind set it explicitly. Arrow functions have no own this: they use the this of the surrounding scope, which makes them ideal for callbacks inside methods.
A classic bug is passing obj.method as a callback (for example to setTimeout or an event listener): it loses its receiver, so this is no longer obj. Fix it with bind or an arrow function.

## Prototypes and classes
Every object has an internal link to a prototype object. When a property is not found on the object itself, the lookup walks up the prototype chain until it finds it or reaches null. Methods defined on a constructor's prototype are shared by all instances instead of being copied into each one. The class syntax (ES2015) is syntactic sugar over this prototype mechanism: extends sets up the prototype chain and super calls the parent constructor or method.
A strong answer distinguishes own properties from inherited ones (Object.hasOwn), and explains that changing a prototype affects every object that inherits from it.

## Equality: == versus ===
=== (strict equality) compares without type conversion: values must have the same type and value. == (loose equality) converts types first, with surprising results such as 0 == "" and null == undefined being true, while null == 0 is false. NaN is not equal to anything, including itself; use Number.isNaN. Objects and arrays are compared by reference, so two arrays with the same items are not equal. Object.is is like === but treats NaN as equal to NaN and distinguishes +0 from -0.
The usual rule is to always use === except for the deliberate x == null check, which matches both null and undefined.

## Truthy, falsy and nullish values
In a boolean context, JavaScript treats false, 0, -0, 0n, "" (empty string), null, undefined and NaN as falsy; everything else is truthy, including "0", "false", [] and {}. The || operator returns the first truthy operand, which breaks defaults when 0 or "" are valid values. The nullish coalescing operator ?? returns the right side only for null or undefined, and optional chaining ?. stops and returns undefined when a value in a property chain is null or undefined.
Example: count || 10 turns a real count of 0 into 10, while count ?? 10 keeps the 0.

## Debounce and throttle
Both limit how often a function runs in response to frequent events such as typing, scrolling or resizing. Debounce waits until the events stop for a given delay and then runs once: right for search-as-you-type or saving a draft. Throttle runs at most once per interval while the events continue: right for scroll position tracking or infinite scroll checks. Both are built with closures that hold a timer id or the time of the last call.
A strong answer picks the right one for the use case and mentions leading and trailing edge options and cancelling the timer when a component unmounts.

## Modules: ES modules and CommonJS
ES modules use import and export, are statically analysable (imports are resolved before the code runs), which allows tree shaking, and are the browser standard. CommonJS (require and module.exports) is Node's original system: it loads modules synchronously at runtime and returns a copy of the exported value, while ES module imports are live bindings. Modern Node supports both, chosen by the file extension (.mjs, .cjs) or the "type" field in package.json.
Dynamic import() returns a promise and lets bundlers split code into chunks that load on demand.

## Array methods: map, filter and reduce
map transforms each element and returns a new array of the same length; filter returns a new array with the elements that pass a test; reduce folds an array into a single value with an accumulator (sums, grouping, building objects); find returns the first match and some or every test conditions. These methods do not mutate the original array, which fits immutable state updates in React. forEach returns nothing and cannot be stopped early; use a for...of loop when you need break or await inside the loop.
Watch out: sort, reverse and splice mutate the array in place; toSorted and toReversed return copies.

## Shallow and deep copies
The spread operator ({...obj}, [...arr]) and Object.assign make shallow copies: top-level properties are copied, but nested objects are still shared, so changing copy.address.city also changes the original. structuredClone makes a deep copy and handles dates, maps, sets and circular references, but not functions or DOM nodes. JSON.parse(JSON.stringify(x)) is an old trick that loses dates, undefined, functions and special numbers.
In React and Redux, state updates must create new objects along the changed path, because the framework detects changes by reference.

## TypeScript basics
TypeScript adds static types to JavaScript and compiles to plain JavaScript; the types are erased at runtime, so they do not validate data coming from an API. Key features: interfaces and type aliases, union types (string | number), generics, type inference, and narrowing with typeof, instanceof, in and discriminated unions. any switches type checking off; unknown is the safe alternative because you must narrow it before use.
Benefits are catching errors at compile time, safer refactoring and better editor support. A strong answer mentions validating external input at runtime (for example with a schema library), since types alone cannot.

## Node.js and the event loop on the server
Node.js runs JavaScript on the server with the V8 engine and libuv. It uses one main thread with non-blocking I/O: network and file operations are handed to the operating system or a thread pool, and their callbacks run on the event loop when they finish. This lets one process handle many concurrent connections cheaply, which suits I/O-bound APIs.
CPU-heavy work (image processing, large JSON parsing, cryptography in a loop) blocks the event loop and stalls every request; move it to worker threads or a separate service. Node runs one process per core at most, so scale out with the cluster module or several containers.

## Memory leaks in JavaScript
JavaScript is garbage-collected: objects are freed when nothing reachable refers to them. Leaks happen when references are kept by accident: event listeners that are never removed, timers (setInterval) that are never cleared, global variables, growing caches or maps without eviction, closures holding large objects, and detached DOM nodes still referenced from code. In single-page apps these build up as users navigate.
To find them, use the browser DevTools memory panel: take heap snapshots before and after an action and compare what keeps growing. WeakMap and WeakRef hold references that do not prevent garbage collection.
