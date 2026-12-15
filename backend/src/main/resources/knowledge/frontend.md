---
topic: frontend
tags: frontend, react, html, css, accessibility, performance, browser
---
# Frontend and React

## React rendering and the virtual DOM
React components are functions that return a description of the UI. When state or props change, React calls the component again, builds a new element tree and compares it with the previous one (reconciliation), then applies only the differences to the real DOM, which is slow to update. A parent re-render re-renders its children by default, even if their props did not change.
A strong answer separates the render phase (calling components, pure, may run more than once) from the commit phase (DOM updates and effects), and notes that re-rendering is usually cheap; only optimize when a profiler shows a real problem.

## Keys in lists
When rendering a list, React uses the key prop to match each item with the element from the previous render. Stable, unique keys (usually an id from the data) let React keep the right DOM nodes and component state when items are added, removed or reordered. Using the array index as the key breaks when the order changes: state such as input text or focus stays with the position, not with the item, and React does extra work.
Keys only need to be unique among siblings, and they should not be generated randomly on each render, because that remounts every item.

## useState and state updates
useState returns the current value and a setter. Calling the setter schedules a re-render; it does not change the variable in the current render, so reading the state right after setting it gives the old value. When the new state depends on the old one, use the updater form, setCount(c => c + 1), so several updates in a row are not lost. React batches updates from the same event into one render. State must be treated as immutable: create new objects and arrays instead of mutating, because React compares by reference.
Keep state minimal: anything that can be computed from props or other state should be computed during render, not stored.

## useEffect and its dependencies
useEffect runs code after the render is committed, to synchronize with something outside React: subscriptions, timers, manual DOM work, or fetching data. The dependency array decides when it runs again: after every render with no array, once after mount with [], and whenever a listed value changes otherwise. The cleanup function runs before the effect runs again and when the component unmounts, to remove listeners, clear timers or cancel requests.
Common mistakes: missing dependencies, which read stale values; objects or functions created during render as dependencies, which change every time; and using an effect to compute derived state that could simply be calculated during render.

## useMemo, useCallback and React.memo
React.memo skips re-rendering a component when its props are shallowly equal to the previous ones. useMemo caches the result of an expensive calculation between renders until its dependencies change; useCallback caches a function so its identity stays the same. They matter mainly together: passing a new callback or object on every render defeats React.memo on the child.
They have a cost (memory and comparison work), so a strong answer says to measure with the React Profiler first, and to prefer simpler fixes such as moving state down closer to where it is used.

## Controlled and uncontrolled components
In a controlled input, React state is the source of truth: value comes from state and onChange updates it, so you can validate, format or disable as the user types. In an uncontrolled input, the DOM keeps the value and you read it when needed with a ref or from the form on submit, which means less code and fewer re-renders. Form libraries such as React Hook Form use uncontrolled inputs for performance.
Switching an input from uncontrolled to controlled (value going from undefined to a string) triggers a React warning; initialise controlled values with an empty string.

## Lifting state up, Context and global state
When two components need the same data, move the state up to their closest common parent and pass it down as props. Passing props through many layers (prop drilling) can be replaced by Context, which makes a value available to any descendant; but every consumer re-renders when the context value changes, so Context suits rarely changing data such as the theme, the current user or the language. Frequently changing or complex shared state fits a store such as Redux Toolkit or Zustand, and server data fits a fetching library such as React Query, which adds caching and refetching.
A strong answer keeps state as local as possible and only lifts it when needed.

## Custom hooks
A custom hook is a function whose name starts with use and that calls other hooks; it lets components share stateful logic (fetching, form handling, subscriptions, local storage) without sharing state itself: each component that calls the hook gets its own copy. The rules of hooks apply: call hooks only at the top level of a component or another hook, never inside conditions or loops, because React identifies hooks by call order.
Example: useDebounce(value, delay) returns the value only after it has stopped changing for the delay, using useState and useEffect with a timer cleanup.

## CSS box model and positioning
Every element is a box made of content, padding, border and margin. With box-sizing: content-box (the default) width covers only the content, so padding and border make the box bigger; box-sizing: border-box includes them, which makes layouts predictable. Vertical margins between blocks can collapse into one. Positioning: static is the normal flow; relative offsets an element from its normal place and becomes the reference for absolute children; absolute removes it from the flow and places it relative to the nearest positioned ancestor; fixed is relative to the viewport; sticky behaves like relative until a scroll threshold, then sticks.
z-index only works within a stacking context, which positioned elements, transforms and opacity can create.

## Flexbox and CSS Grid
Flexbox lays items out in one dimension, a row or a column: justify-content aligns along the main axis, align-items along the cross axis, and flex-grow, flex-shrink and flex-basis decide how items share space. It is ideal for navigation bars, toolbars and centering. Grid lays items out in two dimensions with rows and columns at the same time: grid-template-columns with fr units, repeat(auto-fill, minmax(200px, 1fr)) for responsive card layouts, and named areas for page layouts.
A common rule of thumb: Grid for the overall page layout, Flexbox for aligning content inside components.

## Responsive design
Responsive design adapts one page to every screen size. Tools: the viewport meta tag, fluid widths with percentages, fr and max-width, relative units (rem for font sizes, vw and vh), media queries that change the layout at breakpoints, container queries that react to the parent's size, and responsive images with srcset and sizes so small screens download small files. Mobile-first means writing the base styles for small screens and adding min-width media queries for larger ones.
Test on real devices or the browser's device mode, including touch targets that are large enough to tap.

## Web accessibility (a11y)
Accessible sites work for people using screen readers, keyboards, voice control or magnification. Basics: use semantic HTML (button, nav, main, label, headings in order) instead of clickable divs; give images meaningful alt text; make every action reachable and visible with the keyboard (focus order and focus styles); keep enough color contrast (WCAG AA is 4.5:1 for normal text); associate every input with a label; and do not convey meaning by color alone.
ARIA attributes (aria-label, aria-expanded, role) fill gaps when no native element fits, but the first rule of ARIA is not to use it when a native element does the job. Test with a screen reader and automated tools such as axe or Lighthouse.

## Critical rendering path and Core Web Vitals
To show a page the browser parses HTML into the DOM, CSS into the CSSOM, combines them into the render tree, then does layout and paint. CSS blocks rendering and synchronous scripts block parsing, so put scripts at the end or use defer and async, and inline critical CSS. Google's Core Web Vitals measure the user experience: Largest Contentful Paint (loading speed, aim for under 2.5 s), Interaction to Next Paint (responsiveness, under 200 ms) and Cumulative Layout Shift (visual stability, under 0.1).
Typical fixes: compress and lazy-load images, set image dimensions to prevent layout shift, split JavaScript bundles, and use a CDN with caching.

## Code splitting and lazy loading
Single-page apps tend to ship one large JavaScript bundle that must be downloaded and parsed before the page works. Code splitting breaks it into chunks with dynamic import(), so each route or heavy component loads only when needed; in React, React.lazy with Suspense shows a fallback while the chunk loads. Tree shaking removes unused exports at build time, and analysing the bundle (for example with a bundle analyzer) finds oversized dependencies.
Images and below-the-fold content can be lazy-loaded with loading="lazy" or an IntersectionObserver.

## Browser storage: cookies, localStorage and sessionStorage
Cookies are small (about 4 KB), sent to the server with every request to their domain, and can be made HttpOnly (not readable by JavaScript), Secure (HTTPS only) and SameSite (limits cross-site sending): the right place for session tokens. localStorage keeps about 5 MB of strings per origin with no expiry; sessionStorage is the same but cleared when the tab closes. Both are synchronous and readable by any script on the page, so an XSS bug can steal what is stored there; do not put tokens or secrets in them.
IndexedDB is the asynchronous option for larger structured data, for example in offline-capable apps.

## Server-side rendering and hydration
With client-side rendering the server sends an almost empty HTML page and JavaScript builds the UI, which is slow on first load and weak for SEO. Server-side rendering (SSR) produces the HTML for each request, so content appears quickly and crawlers see it; the browser then hydrates the page, attaching React's event handlers to the existing HTML. Static site generation renders pages at build time, the fastest option for content that rarely changes. Frameworks such as Next.js combine these per page, and React Server Components render parts only on the server and send no JavaScript for them.
A hydration mismatch happens when the server and client render different output, for example from dates or random values.
