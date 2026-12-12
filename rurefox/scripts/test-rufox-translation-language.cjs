/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

const { readFileSync } = require("node:fs");
const path = require("node:path");
const test = require("node:test");
const assert = require("node:assert/strict");
const vm = require("node:vm");

const script = readFileSync(path.resolve(
  __dirname, "../../mobile/android/fenix/app/src/main/assets/extensions/translate/detect.js",
), "utf-8");
const russian = "Здесь подробно объясняется, почему русский текст читается легко и как её используют.";
const english = "An English article explains how the browser reads the page and saves the changes.";
const node = (nodeValue, ignored = false) => ({
  nodeValue, parentElement: { closest: () => (ignored ? {} : null) },
});

function detect({ html = "", main = null, mainLang = html, body = [] }) {
  const timers = [];
  const reports = [];
  const article = main && { nodes: main, closest: () => ({ lang: mainLang }) };
  vm.runInNewContext(script, {
    document: {
      documentElement: { lang: html },
      body: { nodes: body },
      querySelector: () => article,
      createTreeWalker(element) {
        let offset = -1;
        return {
          nextNode: () => ++offset < element.nodes.length,
          get currentNode() { return element.nodes[offset]; },
        };
      },
    },
    NodeFilter: { SHOW_TEXT: 4 },
    browser: { runtime: { sendMessage: report => { reports.push(report); return Promise.resolve(); } } },
    setTimeout: run => timers.push(run),
  });
  return { reports, timers };
}

test("Russian main content beats foreign navigation and a wrong page language", () => {
  const { reports } = detect({ html: "en", main: [node(russian)], body: [node(english.repeat(5))] });
  assert.equal(reports[0].lang, "ru");
  assert.deepEqual(Object.keys(reports[0]).sort(), ["cmd", "lang"]);
});

test("Russian navigation does not suppress translation of an English article", () => {
  const { reports } = detect({
    html: "ru", mainLang: "en-US", main: [node(russian.repeat(6), true), node(english)],
  });
  assert.equal(reports[0].lang, "en");
});

test("a small Russian excerpt does not override the majority language", () => {
  const { reports } = detect({ html: "en", body: [node(english.repeat(3)), node(russian)] });
  assert.equal(reports[0].lang, "en");
});

test("balanced mixed-script pages report mixed language for manual translation", () => {
  const { reports } = detect({ html: "ru-RU", body: [node(english), node(russian)] });
  assert.equal(reports[0].lang, "mul");
});

test("a sparse page gets one delayed check rather than a premature language offer", () => {
  const body = [node("Loading")];
  const { reports, timers } = detect({ html: "en", body });
  assert.equal(reports.length, 0);
  assert.equal(timers.length, 1);
  body.push(node(russian));
  timers[0]();
  assert.equal(reports[0].lang, "ru");
});
