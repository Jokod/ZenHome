/** Lets pending promises run (mocked api calls, chained awaits). */
export async function flush(times = 6) {
  for (let i = 0; i < times; i++) await Promise.resolve();
}

/** A small jsdom File for tests. */
export function file(name, content = "x", type = "application/octet-stream") {
  return new File([content], name, { type });
}

/** Attaches a file list to an <input type=file> (jsdom does not let you assign it directly). */
export function setFiles(input, files) {
  Object.defineProperty(input, "files", { value: files, configurable: true });
}

export function click(node) {
  node.dispatchEvent(new MouseEvent("click", { bubbles: true, cancelable: true }));
}
