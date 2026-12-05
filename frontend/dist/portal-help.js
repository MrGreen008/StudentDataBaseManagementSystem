const studentHelpTopics = [
  {key:'result-correction', test:/^(?=.*\b(results?|scores?|marks?|grades?)\b)(?=.*\b(wrong|incorrect|errors?|mistakes?|missing|correct(?:ion)?|discrepancy)\b)/i,
    office:'RESULT_CORRECTION', panel:'Results'},
  {key:'revaluation', test:/\b(re[ -]?valuation|re[ -]?checking|re[ -]?check|review (my |the )?(score|grade|result|marks?))\b/i,
    office:'REVALUATION', panel:'Results'},
  {key:'attendance', test:/\b(attendance|absent|absence|present|roll call|advis[eo]r|class teacher|class mentor)\b/i,
    answer:'Open Attendance, select a subject, and choose a date to see your class marks. Use Report discrepancy after your instructor finalizes the register. Your class adviser’s contact appears when one is assigned.',
    panel:'Attendance'},
  {key:'backlog', test:/\b(backlogs?|arrears?|supplementary exams?|failed|fail|reappear|retake)\b/i,
    office:'BACKLOG', panel:'Exam schedules'},
  {key:'certificate', test:/\b(bona[ -]?fide|certificates?|proof of enrollment|proof of enrolment)\b/i,
    office:'BONA_FIDE', panel:'Student requests'},
  {key:'scholarship', test:/\b(scholarships?|financial aid|fee waiver)\b/i,
    office:'SCHOLARSHIP', panel:'Student requests'},
  {key:'account', test:/\b(password|login|log in|sign[ -]?in|account support|locked out)\b/i,
    answer:'Use Forgot password on the sign-in page to recover access. If you know your password and want to change it, open the account menu and choose Change password.',
    office:'ACCOUNT_SUPPORT', panel:'Student requests'},
  {key:'bulletins', test:/\b(holidays?|closure|announcements?|bulletins?|notices?|exam forms?|practical (submission|deadlines?)|deadlines?|orientation|events?)\b/i,
    answer:'Academic bulletins lists notices for your account. Choose a topic such as Exam forms, Practical deadline, or Holiday to check dates and any attached documents.',
    panel:'Academic bulletins'},
  {key:'results', test:/\b(results?|marks?|scores?|grades?)\b/i,
    answer:'Open Results and choose a semester. Published marks are grouped by assessment, with each subject’s score and outcome. Use Request review beside a result to request a revaluation or report a correction.',
    panel:'Results'},
  {key:'makeup', test:/\b(re[ -]?midterms?|missed (a |my |the )?midterm)\b/i,
    answer:'A re-midterm is for a subject whose original midterm was marked absent. If the college publishes a replacement for that exam, it appears under your semester in Exam schedules.',
    panel:'Exam schedules'},
  {key:'exams', test:/\b(exams?|examinations?|midterms?|end[ -]?terms?)\b/i,
    answer:'Exam schedules shows the published exam dates, times in IST, and rooms for your courses. Upcoming exams are also listed beneath your weekly Timetable.',
    panel:'Exam schedules'},
  {key:'capstone', test:/\b(capstone|final[ -]year project)\b/i,
    answer:'A capstone is the final-year project. Look under Project in your semester record to see the subject. Results shows marks for any project review or demonstration your college has published.',
    panel:'My academic profile'},
  {key:'courses', test:/\b(enrollments?|enrolments?|enrol(?:l)?ed|semesters?|courses?|subjects?|honou?rs|credits?)\b/i,
    answer:'Open My academic profile and choose a semester to see your theory subjects, practicals, and any project, honours, or minor courses. Enrollments shows when each assigned course is active.',
    panel:'My academic profile'},
  {key:'timetable', test:/\b(timetables?|class schedule|classes|class times?|lectures?|classrooms?|calendar)\b/i,
    answer:'Open Timetable to browse your classes by semester and week. Each class shows its time in IST, room, and instructor. The Overview calendar shows festival holidays, exams, and dated academic notices.',
    panel:'Timetable'},
  {key:'profile', test:/\b(profile|photo|picture|bio|about me|enrollment number|enrolment number)\b/i,
    answer:'Open My profile to view your contact details, current subjects, and enrollment number. Use Edit about me or Change photo to update your introduction and portrait. For corrections to official details, submit an account-support request.',
    panel:'My profile'}
];

const studentHelpSuggestions = [
  ['Timetable','Where is my timetable?'],
  ['Attendance','How do I report an attendance discrepancy?'],
  ['Exams & results','Where are my exam results?'],
  ['Backlog','How do I register for a backlog exam?'],
  ['Certificates','How can I request a bona fide certificate?'],
  ['Scholarships','Who can help me with scholarships?']
];

function matchStudentHelp(question) {
  const normalized = question.normalize('NFKC').trim().replace(/\s+/g,' ');
  if (/\b(attendance|roll call|marked absent|marked present)\b/i.test(normalized)) {
    return studentHelpTopics.find(topic=>topic.key==='attendance');
  }
  // An enrollment number is a profile field, unlike course enrollments.
  if (/\benrol(?:l)?ment number\b/i.test(normalized)) {
    return studentHelpTopics.find(topic=>topic.key==='profile');
  }
  return studentHelpTopics.find(topic=>topic.test.test(normalized));
}

function studentHelpWidgets(dashboard) {
  const launcher = element('button','Student help');
  launcher.type='button';
  launcher.className='student-help-launcher';
  launcher.setAttribute('aria-haspopup','dialog');
  launcher.setAttribute('aria-controls','student-help-dialog');

  const dialog = element('dialog');
  dialog.id='student-help-dialog';
  dialog.className='student-help-dialog';
  dialog.setAttribute('aria-labelledby','student-help-heading');
  const top = element('div'), title = element('h3','Student help');
  top.className='student-help-header';
  title.id='student-help-heading';
  const close = element('button','Close');
  close.type='button';
  close.addEventListener('click',()=>dialog.close());
  top.append(title,close);

  const messages = element('div');
  messages.className='student-help-messages';
  messages.setAttribute('role','log');
  messages.setAttribute('aria-label','Student help messages');
  messages.tabIndex=0;
  const suggestions = element('div');
  suggestions.className='student-help-suggestions';
  suggestions.setAttribute('role','group');
  suggestions.setAttribute('aria-label','Suggested questions');

  const form = element('form'), label = element('label','Your question'), input = element('input');
  form.className='student-help-form';
  input.name='question';
  input.autocomplete='off';
  input.placeholder='Where are my results?';
  input.required=true;
  input.maxLength=300;
  label.append(input);
  const send = element('button','Send');
  const controls = element('div');
  controls.className='student-help-controls';
  const clear = element('button','Clear chat');
  clear.type='button';
  clear.addEventListener('click',()=>reset());
  controls.append(send,clear);
  form.append(label,controls);
  form.addEventListener('submit',event=>{
    event.preventDefault();
    void ask(input.value);
  });

  let sequence=0, busy=false;
  for (const [caption, question] of studentHelpSuggestions) {
    const action=element('button',caption);
    action.type='button';
    action.addEventListener('click',()=>ask(question));
    suggestions.append(action);
  }
  dialog.append(top,messages,suggestions,form);
  dashboard.append(launcher,dialog);
  launcher.addEventListener('click',()=>{
    dialog.showModal();
    input.focus();
  });
  reset(false);

  function reset(focus=true) {
    sequence++;
    setBusy(false);
    input.value='';
    messages.replaceChildren();
    addReply('Ask a question about the student portal, or pick a topic below.');
    if (focus) input.focus();
  }
  function setBusy(active) {
    busy=active;
    send.disabled=active;
    suggestions.querySelectorAll('button').forEach(button=>{button.disabled=active;});
  }
  function addMessage(text, kind) {
    const row=element('div');
    row.className='student-help-message';
    row.dataset.speaker=kind;
    row.append(element('p',text));
    messages.append(row);
    messages.scrollTop=messages.scrollHeight;
    return row;
  }
  function addReply(text, panel, office) {
    const row=addMessage(text,'help');
    if (office) row.append(officeCard(office,false));
    if (panel) {
      const open=element('button','Open '+panel);
      open.type='button';
      open.addEventListener('click',()=>{
        dialog.close();
        const button=[...dashboard.querySelectorAll('.portal-navigation button')]
          .find(item=>item.textContent===panel);
        if (button) {
          button.click();
          button.focus();
        }
      });
      row.append(open);
    }
    messages.scrollTop=messages.scrollHeight;
  }
  async function ask(value) {
    const question=value.trim();
    if (!question || question.length>input.maxLength || busy) return;
    const current=++sequence;
    input.value='';
    addMessage(question,'student');
    const topic=matchStudentHelp(question);
    if (!topic) {
      addReply('I can help with the student portal and direct you to a college office. Try one of the suggested topics or open Help & offices for the directory.',
        'Help & offices');
      input.focus();
      return;
    }
    if (!topic.office) {
      addReply(topic.answer,topic.panel);
      input.focus();
      return;
    }
    setBusy(true);
    const progress=addMessage('Checking the latest office guidance…','help');
    try {
      const routes=await request('/api/student/services/offices');
      if (current!==sequence || !dialog.isConnected) return;
      const office=routes.find(route=>route.kind===topic.office);
      progress.remove();
      if (office) addReply(topic.answer || serviceKinds[topic.office],topic.panel,office);
      else addReply('Check Help & offices for current guidance on this request.', 'Help & offices');
    } catch {
      progress.remove();
      if (current===sequence && dialog.isConnected) {
        addReply('Office guidance is temporarily unavailable. You can still open the relevant portal section.',topic.panel);
      }
    } finally {
      if (current===sequence) {
        setBusy(false);
        if (dialog.open) input.focus();
      }
    }
  }
}
