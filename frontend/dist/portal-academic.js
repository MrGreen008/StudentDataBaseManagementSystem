const campusZone = 'Asia/Kolkata';
const campusDate = new Intl.DateTimeFormat('sv-SE', {timeZone: campusZone, year: 'numeric', month: '2-digit', day: '2-digit'});
const campusDateTime = new Intl.DateTimeFormat('sv-SE', {
  timeZone: campusZone, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit'
});
const campusDisplay = new Intl.DateTimeFormat('en-IN', {timeZone: campusZone, dateStyle: 'medium', timeStyle: 'short'});
const academicMarkChoices = [{value: 'PRESENT', label: 'Present'}, {value: 'ABSENT', label: 'Absent'}];

function academicDateOffset(date, days) {
  const day = new Date(date + 'T00:00:00Z');
  day.setUTCDate(day.getUTCDate() + days);
  return day.toISOString().slice(0, 10);
}
function currentCampusWeek() {
  const today = campusDate.format(new Date());
  const dayOfWeek = new Date(today + 'T00:00:00Z').getUTCDay();
  return academicDateOffset(today, -((dayOfWeek + 6) % 7));
}
function campusInput(value) {
  return value == null ? '' : campusDateTime.format(new Date(value)).replace(' ', 'T');
}
function campusLabel(value) {
  return value == null ? '—' : campusDisplay.format(new Date(value));
}
function academicOption(value, label) {
  return {value, label};
}
function academicAction(label, handler) {
  const button = element('button', label);
  button.type = 'button';
  button.addEventListener('click', async () => {
    button.disabled = true;
    try {
      await handler();
    } catch (error) {
      status.textContent = error.message;
    } finally {
      button.disabled = false;
    }
  });
  return button;
}
function academicSection(dashboard, title, setup) {
  const section = element('section');
  section.append(element('h3', title));
  const content = section.appendChild(element('div'));
  section.refresh = setup(content);
  dashboard.append(section);
}
function academicEditor(area, title, fields, values, save) {
  const form = editor(fields, values, save);
  const close = academicAction('Close', () => area.replaceChildren());
  area.replaceChildren(element('h4', title), form, close);
  return form;
}
function academicPanels(dashboard, account) {
  const api = '/api/' + account.role.toLowerCase() + '/academic';
  if (account.role === 'STUDENT') {
    academicSection(dashboard, 'Enrollments', content => studentCurriculumPanel(content, true));
    academicSection(dashboard, 'Timetable', studentTimetablePanel);
    academicSection(dashboard, 'Attendance', studentAttendancePanel);
    academicSection(dashboard, 'Academic bulletins', studentBulletinPanel);
    academicSection(dashboard, 'Faculty availability', content=>staffAvailabilityPanel(content,account));
    return;
  }
  const admin=account.role==='ADMIN';
  academicSection(dashboard,'Timetable',content=>{
    if (!admin) return timetablePanel(content,api,account.role);
    const selection={};
    return portalSubpanels(content,{
      'Weekly patterns':panel=>weeklySlotsPanel(panel,api,selection),
      'Dated classes':panel=>timetablePanel(panel,api,account.role),
      'Exams':panel=>examsPanel(panel,account.role,{readOnly:true,selection})
    });
  });
  academicSection(dashboard,'Student Attendance',content=>admin ? attendancePanel(content,api) :
    portalSubpanels(content,{
      'Class register':facultyAttendancePanel,
      'Discrepancy reports':panel=>attendancePanel(panel,api)
    }));
  academicSection(dashboard,'Staff availability',content=>staffAvailabilityPanel(content,account));
  academicSection(dashboard,'Academic bulletins',studentBulletinPanel);
}
function teachingRequestsPanel(content, admin, openCollegeSetup) {
  const api = '/api/' + (admin ? 'admin' : 'faculty') + '/teaching-requests';
  const area = element('div'), history = element('div');
  if (admin) {
    const actions = element('div');
    actions.className = 'academic-toolbar';
    actions.append(academicAction('Manage teaching assignments',()=>openCollegeSetup('assignments')),
      academicAction('Manage faculty departments',()=>openCollegeSetup('faculty')),
      academicAction('Manage course offerings',()=>openCollegeSetup('offerings')));
    content.append(actions);
  }
  content.append(area, history);

  async function load() {
    const [rows, choices] = await Promise.all([request(api), admin ? [] : request(api + '/choices')]);
    area.replaceChildren();
    if (!admin) showRequestForm(choices);
    const labels = {PENDING:'Pending',APPROVED:'Approved',DECLINED:'Declined'};
    renderTable(history, rows.map(row=>({...row,status:labels[row.status]})), admin ? review : null, {
      fields:[...(admin ? ['faculty'] : []),'department','course','cohort','term','status'],
      actionLabel:row=>row.status==='Pending' ? 'Review' : null,
      emptyMessage:'No teaching requests yet.', paginate:true
    });
  }

  function showRequestForm(choices) {
    if (!choices.length) {
      area.append(element('h4','Request a teaching assignment'),
        element('p','No offerings are available to request. Ask an administrator to check that your subject has an active course offering in a current or upcoming term. Pending requests and existing assignments are excluded.'));
      return;
    }
    const form = editor(['department','offering_code'], {}, async values=>{
      await mutate(api, {offeringCode:values.offering_code}, 'POST');
      await load();
    });
    const departments = new Map(choices.map(row=>[row.department_code,row.department]));
    replaceWithSelect(form, 'department', [...departments].map(([code,name])=>academicOption(code,name)));
    form.elements.offering_code.closest('label').firstChild.textContent = 'Subject, cohort and term';
    const updateOfferings = ()=>{
      const department = form.elements.department.value;
      replaceWithSelect(form, 'offering_code', choices.filter(row=>row.department_code===department)
        .map(row=>academicOption(row.code,[row.course,row.cohort,row.term,row.code].join(' · '))));
      form.querySelector('button').disabled = !department;
    };
    form.elements.department.addEventListener('change',updateOfferings);
    updateOfferings();
    form.querySelector('button').textContent = 'Request assignment';
    area.append(element('h4','Request a teaching assignment'),form);
  }

  function review(row) {
    async function decide(approve) {
      if (!window.confirm((approve ? 'Approve' : 'Decline') + ' this teaching request?')) return;
      await mutate(api + '/' + row.id, {approve});
      await load();
      status.textContent = approve ? 'Teaching assignment approved.' : 'Teaching request declined.';
    }
    area.replaceChildren(element('h4',row.faculty + ' · ' + row.course),
      element('p',[row.department,row.cohort,row.term,row.offering_code].join(' · ')),
      academicAction('Approve assignment',()=>decide(true)),
      academicAction('Decline request',()=>decide(false)),
      academicAction('Close',()=>area.replaceChildren()));
    revealEditor(area);
  }
  return load;
}
function enrollmentPanel(content, api, admin) {
  const area = element('div'), table = element('div');
  if (admin) content.append(academicAction('Enroll a student', () => edit()));
  content.append(area, table);
  async function load() {
    const rows = await request(api + '/enrollments');
    area.replaceChildren();
    renderTable(table, rows, admin ? row => edit(row).catch(error => { status.textContent = error.message; }) : null, {
      fields: [...(admin ? ['student'] : []), 'course', 'offering_code', 'term_code', 'starts_on', 'ends_on'],
      emptyMessage: admin ? 'No enrollments yet.' : 'No courses have been assigned to your academic profile.',
      paginate: true
    });
  }
  async function edit(row = {}) {
    const options = await request(api + '/enrollment-choices');
    if (!options.length && !row.student_id) {
      area.replaceChildren(element('p','No eligible students and course offerings are available. A student needs an active cohort and the course needs an active offering for that cohort.'));
      return;
    }
    const form = academicEditor(area, row.student_id ? 'Edit enrollment' : 'New enrollment',
      ['student_id', 'offering_code', 'starts_on', 'ends_on'], row, async values => {
        const url = api + '/enrollments/' + encodeURIComponent(values.offering_code) + '/' + values.student_id;
        await mutate(url, {startsOn: values.starts_on, endsOn: values.ends_on, revision: row.revision ?? null});
        await load();
      });
    const students = [...new Map(options.map(item=>[item.student_id,item])).values()];
    replaceWithSelect(form, 'student_id', students
      .map(item => academicOption(item.student_id, item.student + ' · ' + item.department + ' · ' + item.cohort_code)), row.student_id);
    function setOfferings() {
      const offerings = options.filter(item=>item.student_id===form.elements.student_id.value);
      const choices = offerings.map(item=>academicOption(item.offering_code,item.course + ' · ' + item.term));
      replaceWithSelect(form, 'offering_code', choices, row.offering_code);
      form.elements.offering_code.addEventListener('change', () => {
        const offering = offerings.find(item => item.offering_code === form.elements.offering_code.value);
        form.elements.starts_on.value = offering?.starts_on || '';
        form.elements.ends_on.value = offering?.ends_on || '';
      });
    }
    form.elements.student_id.addEventListener('change', setOfferings);
    setOfferings();
    if (row.student_id) {
      for (const field of ['student_id', 'offering_code']) form.elements[field].disabled = true;
      area.append(academicAction('Remove enrollment',async()=>{
        if (!window.confirm('Remove this subject enrollment? Recorded attendance and results prevent removal.')) return;
        await mutate(api+'/enrollments/'+encodeURIComponent(row.offering_code)+'/'+row.student_id,
          {revision:row.revision},'DELETE');
        await load();
      }));
    }
    revealEditor(area);
  }
  return load;
}

function academicPeoplePanel(content,role,unassignedOnly) {
  const student = role === 'STUDENT';
  const type = student ? 'students' : 'faculty';
  const prefix = '/api/admin/setup/';
  const filters = element('div'), area = element('div'), table = element('div');
  const selection = {};
  if (student) content.append(element('p','Create students under Accounts. Assign each student to a department and cohort here before enrolling them in subjects.'));
  content.append(filters,area,table);
  let departments, cohorts, programs;
  async function load() {
    const [accounts,profiles,departmentRows,cohortRows,programRows] = await Promise.all([
      request('/api/admin/accounts'),request(prefix+type),request(prefix+'departments'),
      student ? request(prefix+'cohorts') : [],student ? request(prefix+'programs') : []
    ]);
    departments = new Map(departmentRows.map(row=>[row.code,row]));
    cohorts = new Map(cohortRows.map(row=>[row.code,row]));
    programs = new Map(programRows.map(row=>[row.code,row]));
    const byAccount = new Map(profiles.map(row=>[row.account_id,row]));
    const rows = accounts.filter(account=>account.role===role).map(account=>{
      const profile = byAccount.get(account.id);
      const cohort = cohorts.get(profile?.cohort_code);
      const departmentCode = student ? programs.get(cohort?.program_code)?.department_code : profile?.department_code;
      return {...account,profile,departmentCode,department:departments.get(departmentCode)?.name || 'Unassigned',
        cohort:cohort?.name,profile_status:profile ? (profile.active ? 'Active' : 'Inactive') : 'Unassigned'};
    });
    area.replaceChildren();
    directoryFilters(filters,rows.filter(row=>!unassignedOnly || !row.profile?.active),
      [{key:'department',label:'Department'}],selection,visible=>renderTable(table,visible,edit,{
        fields:['displayName','login','department',...(student ? ['cohort'] : []),'profile_status','enabled'],
        actionLabel:row=>row.profile ? 'Manage placement' : 'Assign department',
        emptyMessage:unassignedOnly ? 'No unassigned or inactive student profiles.' : 'No accounts match.'
      }));
  }
  function edit(row) {
    const profile = row.profile || {};
    const form = academicEditor(area,row.displayName,
      ['department_code',...(student ? ['cohort_code','enrollment_number'] : []),'active'],
      {...profile,department_code:row.departmentCode},async values=>{
        const {department_code, ...studentValues} = values;
        await mutate(prefix+type,{code:profile.code || 'P'+row.id.replaceAll('-','').slice(0,19),
          name:profile.name || row.displayName,account_id:row.id,
          ...(student ? studentValues : values)});
        await load();
      });
    replaceWithSelect(form,'department_code',[...departments.values()].map(item=>academicOption(item.code,item.name)),row.departmentCode);
    if (student) {
      const update = selected=>replaceWithSelect(form,'cohort_code',[...cohorts.values()]
        .filter(item=>item.active && programs.get(item.program_code)?.active
          && programs.get(item.program_code)?.department_code===form.elements.department_code.value)
        .map(item=>academicOption(item.code,item.name)),selected);
      form.elements.department_code.addEventListener('change',()=>update(''));
      update(profile.cohort_code);
      if (row.enabled) area.append(academicAction('Deactivate student sign-in',async()=>{
        if (!window.confirm('Disable this student’s sign-in? Their academic history will be kept.')) return;
        await mutate('/api/admin/accounts/'+row.id+'/permissions',{role:'STUDENT',enabled:false,canPublish:false});
        await load();
      }));
    }
    revealEditor(area);
  }
  return load;
}
function timetablePanel(content, api, role) {
  let week = currentCampusWeek(), requestNumber = 0;
  const admin = role === 'ADMIN', faculty = role === 'FACULTY';
  const toolbar = element('div'), range = element('p'), area = element('div'), table = element('div');
  toolbar.className = 'academic-toolbar';
  range.setAttribute('aria-live', 'polite');
  toolbar.append(academicAction('Previous week', () => step(-7)),
    academicAction('This week', () => { week = currentCampusWeek(); return load(); }),
    academicAction('Next week', () => step(7)));
  if (admin) toolbar.append(academicAction('Schedule class', () => edit()));
  content.append(toolbar, range, area, table);
  function step(days) {
    week = academicDateOffset(week, days);
    return load();
  }
  async function load() {
    const number = ++requestNumber;
    area.replaceChildren();
    table.replaceChildren(element('p', 'Loading timetable…'));
    range.textContent = week + ' to ' + academicDateOffset(week, 6) + ' · Campus time (IST)';
    const rows = await request(api + '/timetable?week=' + week);
    if (number !== requestNumber) return;
    const states = {SCHEDULED: 'Awaiting attendance', SUBMITTED: 'Attendance submitted', CANCELLED: 'Cancelled'};
    const availability = {LEAVE: 'On leave', AVAILABLE: 'Available today', UNAVAILABLE: 'Unavailable'};
    const display = rows.map(row => ({...row, calendar_day:academicDayLabel(campusDateOf(row.starts_at)),
      starts:studentTimeLabel.format(new Date(row.starts_at)),
      ends:campusDateOf(row.starts_at)===campusDateOf(row.ends_at)
        ? studentTimeLabel.format(new Date(row.ends_at)) : campusLabel(row.ends_at),
      attendance: states[row.state], faculty_availability: availability[row.availability] || '—'}));
    const canEdit = row => admin && !row.archived && !row.confirmed && row.state !== 'SUBMITTED';
    const choose = admin || faculty ? row => {
      const open = canEdit(row) ? edit : register;
      open(row).catch(error => { status.textContent = error.message; });
    } : null;
    renderTable(table, display, choose, {
      fields: ['course', 'cohort_code', 'starts', 'ends', 'room', 'instructor', 'attendance',
        'faculty_availability'],groupBy:row=>row.calendar_day,
      actionLabel: row => canEdit(row) ? (row.state==='CANCELLED'?'Reschedule':'Edit')
        : row.state === 'CANCELLED' ? null : row.archived ? 'View register' : 'Open register',
      emptyMessage: 'No classes scheduled for this week.',adjustable:admin
    });
  }
  async function edit(row = {}) {
    const choices = await request(api + '/teaching-choices');
    if (!choices.length) {
      area.replaceChildren(element('p', 'Create an active faculty assignment in College Setup before scheduling.'));
      return;
    }
    const form = academicEditor(area, row.id ? 'Edit class' : 'New class',
      ['assignment', 'room', 'start_time', 'end_time'],
      {room: row.room, start_time: campusInput(row.starts_at), end_time: campusInput(row.ends_at)}, async values => {
        const [offeringCode, instructorId] = values.assignment.split('/');
        await mutate(api + '/sessions/' + id, {
          offeringCode, instructorId, room: values.room,
          startsAt: values.start_time + ':00+05:30', endsAt: values.end_time + ':00+05:30',
          revision: row.revision ?? null
        });
        const lesson = values.start_time.slice(0, 10);
        week = academicDateOffset(lesson, -((new Date(lesson + 'T00:00:00Z').getUTCDay() + 6) % 7));
        await load();
      });
    const id = row.id || crypto.randomUUID();
    replaceWithSelect(form, 'assignment', choices.map(item =>
      academicOption(item.offering_code + '/' + item.instructor_id, item.course + ' · ' + item.offering_code + ' · ' + item.instructor)),
      row.id ? row.offering_code + '/' + row.instructor_id : '');
    for (const key of ['start_time', 'end_time']) {
      const input = form.elements[key];
      input.type = 'datetime-local';
      input.value = campusInput(key === 'start_time' ? row.starts_at : row.ends_at);
      input.closest('label').firstChild.textContent = (key === 'start_time' ? 'Starts' : 'Ends') + ' (IST)';
    }
    if (row.state === 'SCHEDULED') {
      area.append(academicAction('Open register', () => register(row)),cancelClass(row));
    }
    revealEditor(area);
  }
  function cancelClass(row) {
    return academicAction('Cancel class', async () => {
      if (!window.confirm('Cancel this scheduled class?')) return;
      await mutate(api + '/sessions/' + row.id + '/cancel', {revision: row.revision}, 'POST');
      await load();
      status.textContent = 'Class cancelled.';
    });
  }
  async function register(row) {
    const url = api + '/sessions/' + row.id + '/register';
    const record = await request(url);
    if (admin || faculty) {
      const close = academicAction('Close register', () => area.replaceChildren());
      showFacultyClassRegister(area,row,record,url,()=>register(row),()=>{});
      if (admin && record.state === 'SCHEDULED' && !record.archived && !record.students.some(student=>student.mark)) {
        area.append(cancelClass({...row,revision:record.revision}));
      }
      area.append(close);
      revealEditor(area);
    }
  }
  return load;
}

function weeklySlotsPanel(content,api,selection={}) {
  const weekdays=['Monday','Tuesday','Wednesday','Thursday','Friday'];
  const formArea=element('div'), table=element('div'), filters=element('div');
  content.append(element('p','Publish a semester timetable by saving active weekly slots. Assigned faculty and enrolled students see the generated classes in their timetables.'),
    academicAction('Add recurring slot',()=>edit()),filters,formArea,table);
  async function load() {
    const slots=await request(api+'/weekly-slots');
    formArea.replaceChildren();
    directoryFilters(filters,slots.map(slot=>({...slot,day:weekdays[slot.weekday-1]})),[
      {key:'department',label:'Department'},{key:'semester_number',label:'Semester'}
    ],selection,rows=>renderTable(table,rows,row=>edit(row).catch(error=>{status.textContent=error.message;}),{
      fields:['day','start_time','end_time','course','cohort','instructor','room','active'],
      groupBy:row=>[row.department,'Semester '+row.semester_number].join(' · '),groupBeforeColumns:true,
      emptyMessage:'No recurring timetable slots match.',adjustable:true
    }));
  }
  async function edit(row={}) {
    const choices=await request(api+'/teaching-choices');
    const form=academicEditor(formArea,row.id?'Edit recurring slot':'Add recurring slot',
      ['assignment','weekday','start_time','end_time','room','active'],row,async values=>{
        const [offeringCode,instructorId]=values.assignment.split('/');
        await mutate(api+'/weekly-slots/'+id,{
          offeringCode,instructorId,weekday:Number(values.weekday),startTime:values.start_time,
          endTime:values.end_time,room:values.room,active:values.active,revision:row.revision ?? null
        });
        await load();
      });
    const id=row.id || crypto.randomUUID();
    form.elements.active.closest('label').firstChild.textContent = 'Publish recurring slot';
    const save = form.querySelector('button');
    const updateSaveLabel = ()=>{save.textContent = form.elements.active.checked ? 'Save and publish' : 'Save inactive slot';};
    form.elements.active.addEventListener('change',updateSaveLabel);
    updateSaveLabel();
    replaceWithSelect(form,'assignment',choices.filter(item=>item.semester_number).map(item=>academicOption(
      item.offering_code+'/'+item.instructor_id,
      item.course+' · Semester '+item.semester_number+' · '+item.cohort_code+' · '+item.instructor)),
    row.offering_code?row.offering_code+'/'+row.instructor_id:'');
    replaceWithSelect(form,'weekday',weekdays.map((day,index)=>academicOption(String(index+1),day)),String(row.weekday || 1));
    for (const key of ['start_time','end_time']) {
      form.elements[key].type='time';
      form.elements[key].value=(row[key] || '').slice(0,5);
    }
    revealEditor(formArea);
  }
  return load;
}

function attendanceArchivePanel(content,api) {
  return async function load() {
    const terms=await request(api+'/attendance-terms');
    const rows=terms.map(term=>({...term,attendance_status:term.attendance_closed_at?'Archived':term.ended?'Ready to review':'In progress'}));
    renderTable(content,rows,async term=>{
      if (!window.confirm('Archive attendance for '+term.name+'?')) return;
      try {
        await mutate(api+'/attendance-terms/'+encodeURIComponent(term.code)+'/archive',{},'POST');
        await load();
      } catch(error) { status.textContent=error.message; }
    },{
      fields:['name','semester_number','ends_on','attendance_status'],
      actionLabel:term=>term.ended && !term.attendance_closed_at?'Archive term':null
    });
  };
}

function attendancePanel(content, api) {
  const reports = element('div'), area = element('div');
  content.append(element('h4', 'Discrepancy reports'), reports, area);
  async function load() {
    const cases = await request(api + '/reports');
    area.replaceChildren();
    renderTable(reports, cases.map(row => ({...row, class_date: campusLabel(row.starts_at), reviewed: campusLabel(row.reviewed_at)})),
      decide, {
        fields: ['student', 'course', 'class_date', 'explanation', 'original_mark',
          'decision', 'corrected_mark', 'review_reason', 'reviewed'],
        actionLabel: row => row.decision === 'OPEN' ? 'Review' : null,
        emptyMessage: 'No discrepancies reported.'
      });
  }
  function decide(row) {
    const form = academicEditor(area, 'Review ' + row.student + '’s attendance',
      ['decision', 'corrected_mark', 'summary'], {decision: 'ACCEPTED'}, async values => {
        const accepted = values.decision === 'ACCEPTED';
        await mutate(api + '/reports/' + row.id + '/decision', {
          revision: row.revision, accepted, correctedMark: accepted ? values.corrected_mark : null, reason: values.summary
        });
        await load();
      });
    form.before(element('p', row.explanation));
    form.elements.summary.maxLength = 1000;
    form.elements.summary.closest('label').firstChild.textContent = 'Reason for decision';
    replaceWithSelect(form, 'decision', [academicOption('ACCEPTED', 'Accept and correct'), academicOption('REJECTED', 'Reject')], 'ACCEPTED');
    replaceWithSelect(form, 'corrected_mark', academicMarkChoices.filter(choice => choice.value !== row.original_mark), '');
    form.elements.decision.addEventListener('change', () => {
      const corrected = form.elements.corrected_mark;
      corrected.required = form.elements.decision.value === 'ACCEPTED';
      corrected.closest('label').hidden = !corrected.required;
    });
    revealEditor(area);
  }
  return load;
}
function availabilityPanel(content, api, account) {
  const admin = account.role === 'ADMIN';
  const area = element('div'), table = element('div'), toolbar = element('div');
  toolbar.className = 'academic-toolbar';
  toolbar.append(academicAction('Add planned leave', () => edit({}, 'LEAVE')),
    academicAction('Set today’s availability', () => edit({}, 'AVAILABLE')));
  content.append(toolbar, area, table);
  let rows = [];
  async function load() {
    rows = await request(api + '/availability');
    area.replaceChildren();
    renderTable(table, rows.map(row => ({...row, last_updated: campusLabel(row.updated_at)})), row =>
      edit(row, row.daily ? 'AVAILABLE' : 'LEAVE').catch(error => { status.textContent = error.message; }), {
        fields: [...(admin ? ['instructor'] : []), 'starts_on', 'ends_on', 'state', 'notes', 'last_updated'],
        actionLabel: row => row.state === 'WITHDRAWN' ? null
          : !row.daily || row.starts_on === campusDate.format(new Date()) ? 'Edit' : null
      });
  }
  async function edit(row, type) {
    const today = campusDate.format(new Date());
    const daily = type !== 'LEAVE';
    const faculty = admin ? await request('/api/admin/setup/faculty') : [];
    if (admin && !faculty.some(item => item.active)) {
      area.replaceChildren(element('p', 'Create an active faculty profile in College Setup first.'));
      return;
    }
    const current = row.instructor_id || (admin ? '' : account.id);
    const values = {...row, instructor_id: current, state: row.state || type,
      starts_on: row.starts_on || today, ends_on: row.ends_on || today};
    const fields = [...(admin ? ['instructor_id'] : []), ...(daily ? ['state'] : ['starts_on', 'ends_on']), 'notes'];
    const form = academicEditor(area, daily ? 'Today’s availability · ' + today : 'Planned leave', fields, values, async input => {
      const instructorId = admin ? input.instructor_id : account.id;
      const existing = row.id ? row : daily ? rows.find(item => item.daily && item.state !== 'WITHDRAWN'
        && item.instructor_id === instructorId && item.starts_on === today) : undefined;
      await save(existing?.id || id, {
        instructorId, startsOn: daily ? today : input.starts_on, endsOn: daily ? today : input.ends_on,
        state: daily ? input.state : 'LEAVE', notes: input.notes || null, revision: existing?.revision ?? null
      });
    });
    const id = crypto.randomUUID();
    async function save(key, payload) {
      await mutate(api + '/availability/' + key, payload);
      await load();
    }
    if (admin) {
      replaceWithSelect(form, 'instructor_id', faculty.filter(item => item.active)
        .map(item => academicOption(item.account_id, item.name)), current);
      if (row.id) form.elements.instructor_id.disabled = true;
    }
    form.elements.notes.required = false;
    form.elements.notes.maxLength = 500;
    form.elements.notes.closest('label').firstChild.textContent = 'Staff-only notes (optional)';
    if (daily) {
      replaceWithSelect(form, 'state', [academicOption('AVAILABLE', 'Available'), academicOption('UNAVAILABLE', 'Unavailable')], values.state);
    }
    if (row.id) {
      area.append(academicAction('Withdraw update', async () => {
        await save(row.id, {instructorId: row.instructor_id, startsOn: row.starts_on,
          endsOn: row.ends_on, state: 'WITHDRAWN', notes: row.notes, revision: row.revision});
        status.textContent = 'Availability update withdrawn.';
      }));
    }
    revealEditor(area);
  }
  return load;
}
