const examStates = {DRAFT: 'Draft', SCHEDULED: 'Scheduled', CANCELLED: 'Cancelled', RELEASED: 'Results published'};
const examAssessments = {
  MIDTERM_1:'Midterm 1', MIDTERM_2:'Midterm 2', RE_MIDTERM:'Re-midterm',
  END_SEM:'End-sem examination', END_SEM_PRACTICAL:'End-sem practicals', OTHER:'Other assessments'
};
const serviceKinds = {
  BACKLOG: 'Backlog registration', REVALUATION: 'Revaluation', RESULT_CORRECTION: 'Result correction',
  BONA_FIDE: 'Bona fide certificate', SCHOLARSHIP: 'Scholarship guidance', ACCOUNT_SUPPORT: 'Account support'
};
const serviceStates = {
  SUBMITTED: 'Submitted', IN_REVIEW: 'In review', APPROVED: 'Approved', REJECTED: 'Rejected', COMPLETED: 'Completed'
};
const generalServices = ['BONA_FIDE', 'SCHOLARSHIP', 'ACCOUNT_SUPPORT'];
const examFields = ['subject','exam_day','start_time','end_time','location','exam_status'];

function examScheduleRow(row) {
  const day=campusDateOf(row.starts_at), examType=row.kind==='REGULAR'?row.assessment:'BACKLOG';
  const label=examType==='BACKLOG'?'Backlog':examType==='OTHER'
    ? row.title.replace(row.course+' · ','') : examAssessments[examType];
  const prefix=row.department+' · ';
  return {...row,
    subject:row.course.startsWith(prefix)?row.course.slice(prefix.length):row.course,
    location:row.room,exam_day:academicDayLabel(day),start_time:studentTimeLabel.format(new Date(row.starts_at)),
    end_time:day===campusDateOf(row.ends_at)?studentTimeLabel.format(new Date(row.ends_at)):campusLabel(row.ends_at),
    exam_type:examType,label,exam_status:examStates[row.state]};
}

function studentServicePanels(dashboard, account) {
  academicSection(dashboard, 'Exam schedules', content => account.role==='STUDENT'
    ? studentExamSchedulePanel(content) : examsPanel(content,account.role));
  if (account.role === 'ADMIN') {
    academicSection(dashboard, 'Student requests', content => serviceRequestsPanel(content, true));
    academicSection(dashboard, 'Office guidance', content => serviceOfficesPanel(content, true));
  } else if (account.role === 'STUDENT') {
    academicSection(dashboard, 'Results', studentResultsPanel);
    academicSection(dashboard, 'Student requests', content => serviceRequestsPanel(content, false));
    academicSection(dashboard, 'Help & offices', content => serviceOfficesPanel(content, false));
  } else {
    academicSection(dashboard,'Exam duties',facultyExamDutyPanel);
  }
}

function examsPanel(content, role, {readOnly=false,selection={}}={}) {
  const admin = role === 'ADMIN';
  const api = '/api/' + role.toLowerCase() + '/exams';
  const area = element('div'), table = element('div');
  const filters=element('div');
  if (admin && !readOnly) content.append(academicAction('Create exam', () => edit()));
  content.append(element('p', 'Exam times are shown in IST.'), filters, area, table);
  async function load() {
    const exams = await request(api);
    area.replaceChildren();
    const rows = exams.map(examScheduleRow);
    const group=row=>[row.department,row.semester_number?'Semester '+row.semester_number:null,
      row.label,row.cohort_code].filter(Boolean).join(' · ');
    const types=[...Object.keys(examAssessments),'BACKLOG'];
    const draw=visible=>renderTable(table, [...visible].sort((a,b)=>(a.department||'').localeCompare(b.department||'')
        || (a.semester_number||0)-(b.semester_number||0) || types.indexOf(a.exam_type)-types.indexOf(b.exam_type)
        || group(a).localeCompare(group(b))
        || Date.parse(a.starts_at)-Date.parse(b.starts_at)), admin && !readOnly ? choose : null, {
      fields: admin ? [...examFields,'max_score','pass_score'] : examFields,
      actionLabel: 'Manage',
      emptyMessage: 'No exam schedules match these filters.',groupBy:group,adjustable:readOnly
    });
    if(admin) directoryFilters(filters,rows,[
      {key:'department',label:'Department'},{key:'semester_number',label:'Semester'},
      {key:'exam_type',label:'Exam type',labels:{...examAssessments,BACKLOG:'Backlog'}}
    ],selection,draw);
    else draw(rows);
    return rows;
  }
  function choose(row) {
    manage(row).catch(error => { status.textContent = error.message; });
  }
  async function manage(row) {
    const heading = element('h4', row.title);
    const controls = element('div');
    controls.className = 'academic-toolbar';
    area.replaceChildren(heading, controls);
    if (['DRAFT', 'SCHEDULED'].includes(row.state)) controls.append(academicAction('Edit exam', () => edit(row)));
    controls.append(academicAction('Invigilators',()=>examInvigilators(area,row)));
    if (row.state === 'CANCELLED' || row.state === 'DRAFT') {
      revealEditor(area);
      return;
    }
    const roster = await request(api + '/' + row.id + '/roster');
    if (!area.contains(controls)) return;
    const marks = element('div'), scoreEditor = element('div');
    const complete = roster.length > 0 && roster.every(entry => entry.eligible && entry.revision != null);
    const count = roster.filter(entry => entry.eligible && entry.revision != null).length;
    area.append(element('p', count + ' marked of ' + roster.filter(entry => entry.eligible).length + ' eligible students'),
      scoreEditor, marks);
    if (row.state === 'SCHEDULED' && complete) {
      controls.append(academicAction('Publish results', async () => {
        if (!window.confirm('Publish these results to the students on this register?')) return;
        await mutate(api + '/' + row.id + '/release', {revision: row.revision}, 'POST');
        await load();
        status.textContent = 'Results published.';
      }));
    }
    renderTable(marks, roster.map(entry=>({...entry,result:entry.absent?'Absent':entry.score})),
      row.state === 'SCHEDULED' ? entry => editScore(row, entry, scoreEditor) : null, {
      fields: ['student', 'result', 'eligible'],
      actionLabel: entry => entry.eligible ? 'Enter score' : 'Review draft score',
      emptyMessage: 'No eligible students. Check enrollment or approved backlog registrations.'
    });
    revealEditor(area);
  }
  async function edit(row = {}) {
    const [offerings,exams] = await Promise.all([request('/api/admin/setup/offerings'),request(api)]);
    const form = academicEditor(area, row.id ? 'Edit exam' : 'New exam',
      ['title', 'offering_code', 'kind', 'assessment', 'makeup_exam_for', 'room', 'start_time', 'end_time',
        'max_score', 'pass_score', 'state'],
      {max_score: 100, pass_score: 40, ...row}, async values => {
        await mutate(api + '/' + id, {
          title: values.title, offeringCode: values.offering_code, kind: values.kind, room: values.room,
          startsAt: values.start_time + ':00+05:30', endsAt: values.end_time + ':00+05:30',
          maxScore: Number(values.max_score), passScore: Number(values.pass_score),
          state: values.state, revision: row.revision ?? null,
          assessment:values.kind==='BACKLOG'?'OTHER':values.assessment,
          makeupExamFor:values.assessment==='RE_MIDTERM' && values.kind==='REGULAR'?values.makeup_exam_for:null
        });
        await load();
      });
    const id = row.id || crypto.randomUUID();
    replaceWithSelect(form, 'offering_code',
      offerings.map(item => academicOption(item.code, item.name + ' · ' + item.cohort_code + ' · ' + item.term_code)),
      row.offering_code);
    replaceWithSelect(form, 'kind', [academicOption('REGULAR', 'Regular'), academicOption('BACKLOG', 'Backlog')],
      row.kind || 'REGULAR');
    replaceWithSelect(form,'assessment',Object.entries(examAssessments).map(([value,label])=>academicOption(value,label)),
      row.assessment || 'OTHER');
    function setMakeup() {
      const regular=form.elements.kind.value==='REGULAR';
      const makeup=regular && form.elements.assessment.value==='RE_MIDTERM';
      form.elements.assessment.closest('label').hidden=!regular;
      const offering=form.elements.offering_code.value;
      const previous=form.elements.makeup_exam_for.value;
      const choices=exams.filter(exam=>exam.state==='RELEASED' && exam.offering_code===offering
        && ['MIDTERM_1','MIDTERM_2'].includes(exam.assessment)).map(exam=>academicOption(exam.id,exam.title));
      replaceWithSelect(form,'makeup_exam_for',choices,choices.some(item=>item.value===previous)?previous:'',
        !makeup);
      form.elements.makeup_exam_for.closest('label').hidden=!makeup;
    }
    for (const key of ['kind','offering_code','assessment']) form.elements[key].addEventListener('change',setMakeup);
    setMakeup();
    const states = row.id ? ['DRAFT', 'SCHEDULED', 'CANCELLED'] : ['DRAFT', 'SCHEDULED'];
    replaceWithSelect(form, 'state', states.map(value => academicOption(value, examStates[value])), row.state || 'DRAFT');
    for (const field of ['start_time', 'end_time']) {
      const input = form.elements[field];
      input.type = 'datetime-local';
      input.value = campusInput(field === 'start_time' ? row.starts_at : row.ends_at);
      input.closest('label').firstChild.textContent = field === 'start_time' ? 'Starts (IST)' : 'Ends (IST)';
    }
    for (const field of ['max_score', 'pass_score']) {
      const input = form.elements[field];
      input.type = 'number';
      input.min = '0.01';
      input.max = '99999.99';
      input.step = '0.01';
    }
    form.elements.title.maxLength = 140;
    form.elements.room.maxLength = 80;
    revealEditor(area);
  }
  function editScore(exam, entry, scoreEditor) {
    const url = api + '/' + exam.id + '/scores/' + entry.student_id;
    if (entry.eligible) {
      const form = academicEditor(scoreEditor, 'Score for ' + entry.student, ['exam_attendance','score'], entry, async values => {
        const absent=values.exam_attendance==='ABSENT';
        await mutate(url, {score:absent?null:Number(values.score),absent,
          examRevision: exam.revision, revision: entry.revision ?? null});
        await refreshRegister(exam.id);
      });
      configureScore(form.elements.score, exam.max_score, true);
      replaceWithSelect(form,'exam_attendance',[academicOption('PRESENT','Enter score'),academicOption('ABSENT','Absent')],
        entry.absent?'ABSENT':'PRESENT');
      function showScore() {
        const shown=form.elements.exam_attendance.value==='PRESENT';
        form.elements.score.required=shown;
        form.elements.score.closest('label').hidden=!shown;
      }
      form.elements.exam_attendance.addEventListener('change',showScore);
      showScore();
    } else {
      scoreEditor.replaceChildren(element('p', entry.student + ' is outside the current exam roster.'));
    }
    if (entry.revision != null) {
      scoreEditor.append(academicAction('Discard draft score', async () => {
        if (!window.confirm('Discard this draft score?')) return;
        await mutate(url, {revision: entry.revision}, 'DELETE');
        await refreshRegister(exam.id);
        status.textContent = 'Draft score discarded.';
      }));
    }
    revealEditor(scoreEditor);
  }
  async function refreshRegister(id) {
    const rows = await load();
    const exam = rows.find(row => row.id === id);
    if (exam) await manage(exam);
  }
  return load;
}

async function examInvigilators(area,row) {
  const api='/api/admin/exams/'+row.id+'/invigilators';
  const [assigned,accounts]=await Promise.all([request(api),request('/api/admin/accounts')]);
  const list=element('div'), editorArea=element('div');
  const reload=()=>examInvigilators(area,row);
  area.replaceChildren(element('h4',row.title+' · Invigilators'),editorArea,list);
  renderTable(list,assigned,entry=>{
    mutate(api+'/'+entry.id,{active:false}).then(reload).catch(error=>{status.textContent=error.message;});
  },{fields:['display_name'],actionLabel:'Remove assignment',emptyMessage:'No invigilators assigned.'});
  const existing=new Set(assigned.map(item=>item.id));
  const available=accounts.filter(a=>a.enabled && a.role==='FACULTY' && !existing.has(a.id));
  if (available.length && ['DRAFT','SCHEDULED'].includes(row.state)) {
    const form=academicEditor(editorArea,'Assign a faculty member',['faculty'],{},async values=>{
      await mutate(api+'/'+values.faculty,{active:true});
      await reload();
    });
    replaceWithSelect(form,'faculty',available.map(a=>academicOption(a.id,a.displayName)),'');
    form.querySelector('button').textContent='Assign invigilator';
  }
  revealEditor(area);
}

function configureScore(input, maximum, required) {
  input.type = 'number';
  input.min = '0';
  input.max = maximum;
  input.step = '0.01';
  input.required = required;
}

function submitServiceRequest(area, kind, examId, title, refresh, kinds = [kind]) {
  const id = crypto.randomUUID();
  const editable = kinds.length > 1;
  const form = academicEditor(area, title, [...(editable ? ['service'] : []), 'summary'], {service: kind},
    async values => {
      await mutate('/api/student/services/requests/' + id,
        {kind: editable ? values.service : kind, examId, details: values.summary});
      await refresh();
      status.textContent = 'Request submitted. Follow its status in Student requests.';
    });
  if (editable) {
    replaceWithSelect(form, 'service', kinds.map(value => academicOption(value, serviceKinds[value])), kind);
  }
  form.elements.summary.maxLength = 1000;
  form.elements.summary.closest('label').firstChild.textContent = 'Request details';
  form.querySelector('button').textContent = 'Submit request';
  if (kind === 'ACCOUNT_SUPPORT' || kinds.includes('ACCOUNT_SUPPORT')) {
    form.before(element('p', 'Keep passwords and verification codes private.'));
  }
  revealEditor(area);
}

function serviceRequestsPanel(content, admin) {
  const api = admin ? '/api/admin/student-services/requests' : '/api/student/services/requests';
  const area = element('div'), table = element('div');
  if (!admin) content.append(academicAction('New service request',
    () => submitServiceRequest(area, 'BONA_FIDE', null, 'New student request', load, generalServices)));
  content.append(area, table);
  async function load() {
    const rows = await request(api);
    area.replaceChildren();
    renderTable(table, rows.map(row => ({...row, request_type: serviceKinds[row.kind],
      request_status: serviceStates[row.state], received: campusLabel(row.created_at), reviewed: campusLabel(row.reviewed_at)})),
      openCase, {
        fields: [...(admin ? ['student'] : []), 'request_type', 'exam', 'request_status', 'office', 'received', 'reviewed'],
        actionLabel: row => admin && nextStatuses(row).length ? 'Review' : 'View',
        emptyMessage: 'No student requests yet.'
      });
  }
  function nextStatuses(row) {
    if (row.state === 'SUBMITTED') return ['IN_REVIEW', 'APPROVED', 'REJECTED'];
    if (row.state === 'IN_REVIEW') return ['APPROVED', 'REJECTED'];
    if (row.state === 'APPROVED' && generalServices.includes(row.kind)) return ['COMPLETED'];
    return [];
  }
  function openCase(row) {
    area.replaceChildren(element('h4', serviceKinds[row.kind]), element('p', serviceStates[row.state]),
      element('p', row.details));
    if (row.response) area.append(element('h5', 'Office response'), element('p', row.response));
    if (row.old_score != null) {
      area.append(element('p', row.new_score == null ? 'Score confirmed at ' + row.old_score
        : 'Score adjusted from ' + row.old_score + ' to ' + row.new_score));
    }
    area.append(officeCard(row, false));
    const next = nextStatuses(row);
    if (admin && next.length) {
      const isResult = ['REVALUATION', 'RESULT_CORRECTION'].includes(row.kind);
      const review = element('div');
      area.append(review);
      const form = academicEditor(review, 'Review request', ['decision', 'summary', ...(isResult ? ['score'] : [])],
        {decision: next[0]}, async values => {
          await mutate(api + '/' + row.id, {state: values.decision, response: values.summary, revision: row.revision,
            score: isResult && values.decision === 'APPROVED' && values.score !== '' ? Number(values.score) : null});
          await load();
        });
      replaceWithSelect(form, 'decision', next.map(value => academicOption(value, serviceStates[value])), next[0]);
      form.elements.summary.maxLength = 1000;
      form.elements.summary.closest('label').firstChild.textContent = 'Office response';
      if (isResult) {
        const input = form.elements.score;
        const label = input.closest('label');
        label.firstChild.textContent = 'New score';
        function toggleScore() {
          label.hidden = form.elements.decision.value !== 'APPROVED';
          configureScore(input, row.max_score, !label.hidden && row.kind === 'RESULT_CORRECTION');
        }
        form.elements.decision.addEventListener('change', toggleScore);
        toggleScore();
      }
    }
    revealEditor(area);
  }
  return load;
}

function officeCard(row, includeTopic) {
  const article = element('article');
  article.className = 'inbox-notice';
  if (includeTopic) article.append(element('h4', serviceKinds[row.kind]));
  article.append(element('strong', row.office), element('p', row.instructions));
  if (row.email) {
    const contact = element('a', row.email);
    contact.href = 'mailto:' + encodeURIComponent(row.email).replace('%40', '@');
    article.append(contact);
  }
  return article;
}

function serviceOfficesPanel(content, admin) {
  const api = admin ? '/api/admin/student-services/offices' : '/api/student/services/offices';
  const area = element('div'), offices = element('div');
  content.append(area, offices);
  async function load() {
    const rows = await request(api);
    area.replaceChildren();
    offices.replaceChildren(...rows.map(row => {
      const article = officeCard(row, true);
      if (admin) article.append(academicAction('Edit guidance', () => edit(row)));
      return article;
    }));
  }
  function edit(row) {
    const form = academicEditor(area, serviceKinds[row.kind], ['office', 'email', 'summary'],
      {...row, summary: row.instructions}, async values => {
        await mutate(api + '/' + row.kind, {
          office: values.office, email: values.email || null, instructions: values.summary, revision: row.revision
        });
        await load();
      });
    form.elements.email.type = 'email';
    form.elements.email.required = false;
    form.elements.email.maxLength = 254;
    form.elements.office.maxLength = 120;
    form.elements.summary.maxLength = 1000;
    form.elements.summary.closest('label').firstChild.textContent = 'Instructions';
    revealEditor(area);
  }
  return load;
}
