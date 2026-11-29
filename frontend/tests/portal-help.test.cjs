const {test} = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const context = vm.createContext({});
vm.runInContext(readFileSync(path.join(__dirname,'../dist/portal-help.js'),'utf8'),context);
const match = context.matchStudentHelp;

test('academic questions go to the correct student section', () => {
  assert.equal(match('Where is my timetable?').panel,'Timetable');
  assert.equal(match('Where are my exam results?').panel,'Results');
  assert.equal(match('When is the exam form due?').panel,'Academic bulletins');
  assert.equal(match('What is my enrolment number?').panel,'My profile');
  assert.equal(match('Which courses am I enrolled in?').panel,'My academic profile');
  assert.match(match('What is a capstone project?').answer,/final-year project/);
});

test('attendance discrepancies take precedence over result corrections', () => {
  assert.equal(match('My attendance marks are wrong.').panel,'Attendance');
  assert.equal(match('I was marked absent.').panel,'Attendance');
  assert.equal(match('There is a mistake in my exam score.').office,'RESULT_CORRECTION');
  assert.equal(match('How can I request a revaluation?').office,'REVALUATION');
});

test('service questions request office guidance and unsupported questions have no match', () => {
  assert.equal(match('How do I register for a supplementary exam?').office,'BACKLOG');
  assert.equal(match('I need a bona fide certificate.').office,'BONA_FIDE');
  assert.equal(match('How can I apply for a SCHOLARSHIP?').office,'SCHOLARSHIP');
  assert.equal(match('I forgot my password.').office,'ACCOUNT_SUPPORT');
  assert.equal(match('What is the weather next weekend?'),undefined);
});
