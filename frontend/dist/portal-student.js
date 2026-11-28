const studentCourseKinds = {THEORY:'Theory', PRACTICAL:'Practical', PROJECT:'Project', HONOURS:'Honours', MINOR:'Minor'};
const studentCalendarTypes = {
  present:'Present', absent:'Absent', class:'Class', holiday:'Holiday', exam:'Exam', deadline:'Deadline'
};
const studentDateLabel = new Intl.DateTimeFormat('en-IN', {timeZone:'UTC', day:'numeric', month:'long', year:'numeric'});
const studentMonthLabel = new Intl.DateTimeFormat('en-IN', {timeZone:'UTC', month:'long', year:'numeric'});
const studentDayLabel = new Intl.DateTimeFormat('en-IN', {timeZone:'UTC', weekday:'long', day:'numeric', month:'short'});
const studentTimeLabel = new Intl.DateTimeFormat('en-IN', {timeZone:campusZone, hour:'numeric', minute:'2-digit'});

function academicDayLabel(date) {
  return studentDateLabel.format(new Date(date + 'T00:00:00Z'));
}
function campusToday() {
  return campusDate.format(new Date());
}
function campusDateOf(instant) {
  return campusDate.format(new Date(instant));
}
function studentGoTo(title) {
  [...document.querySelectorAll('.portal-navigation button')].find(button => button.textContent === title)?.click();
}
function studentThemes(profile) {
  const department = profile.department_code;
  document.body.dataset.departmentTheme = ['cse','it','aids','aiml','ct'].includes(department) ? 'computing'
    : ['me','robotics','ce','design'].includes(department) ? 'mechanical'
    : ['ece','etc','eee'].includes(department) ? 'electronics' : 'campus';
}

async function studentOverview(dashboard, account, section = element('section')) {
  const [profile, notices] = await Promise.all([request('/api/student/workspace-profile'),request('/api/portal/notices')]);
  studentThemes(profile);
  section.className = 'student-overview';
  section.refresh = () => studentOverview(dashboard, account, section);
  const hero = element('div');
  hero.className = 'student-hero';
  const intro = element('div');
  intro.append(element('p', academicDayLabel(campusToday())), element('h4','Welcome, ' + account.displayName),
    element('p', [profile.program, profile.cohort].filter(Boolean).join(' · ') || 'Student portal'));
  hero.append(intro);
  const links = element('div');
  links.className = 'academic-toolbar student-shortcuts';
  for (const [label,target] of [['Weekly timetable','Timetable'],['Attendance','Attendance'],['My results','Results']]) {
    links.append(academicAction(label, () => studentGoTo(target)));
  }
  const columns = element('div'), noticesPanel = element('div'), schedule = element('div');
  columns.className = 'student-overview-grid';
  noticesPanel.append(element('h4','Latest notices'));
  if (!notices.length) noticesPanel.append(element('p','No new notices for your account.'));
  else noticesPanel.append(...notices.slice(0,3).map(noticeCard));
  if (notices.length>3) {
    const more = academicAction('Show all notices', () => {
      more.replaceWith(...notices.slice(3).map(noticeCard));
    });
    noticesPanel.append(more);
  }
  schedule.className = 'student-calendar-card';
  schedule.append(element('h4','Academic calendar'));
  const calendar = schedule.appendChild(element('div'));
  columns.append(noticesPanel, schedule);
  section.replaceChildren(element('h3','Overview'), hero, links, columns);
  if (!section.isConnected) dashboard.append(section);
  await studentMonthCalendar(calendar, {compact:true})();
}

function studentMonthEvents(data) {
  const marks = new Map(data.attendance.map(mark => [mark.session_id, mark]));
  const events = new Map();
  function add(date, item) {
    if (!events.has(date)) events.set(date, []);
    events.get(date).push(item);
  }
  for (const lesson of data.classes) {
    if (lesson.state === 'CANCELLED') continue;
    const mark = marks.get(lesson.id);
    const type = mark ? mark.mark.toLowerCase() : 'class';
    add(campusDateOf(lesson.starts_at), {type, title:lesson.course, mark,
      detail:studentTimeLabel.format(new Date(lesson.starts_at))+' · '+lesson.room
        +(mark ? '' : lesson.state === 'SUBMITTED' ? '' : Date.parse(lesson.starts_at)<Date.now() ? ' · Awaiting attendance' : '')});
  }
  for (const exam of data.exams) {
    add(campusDateOf(exam.starts_at), {type:'exam',title:exam.title,
      detail:studentTimeLabel.format(new Date(exam.starts_at))+' · '+exam.room});
  }
  for (const notice of data.notices) {
    add(notice.event_on, {type:notice.topic==='HOLIDAY'?'holiday':'deadline',title:notice.title,
      detail:noticeTopics[notice.topic]});
  }
  return events;
}

function studentMonthCalendar(content, {compact = false, report, openReports = () => new Set(), selectedDay, monthLoaded} = {}) {
  let month = campusToday().slice(0, 7) + '-01';
  let selected = campusToday(), sequence = 0, events = new Map();
  const controls = element('div'), heading = element('p'), grid = element('div');
  const details = element('div'), legend = element('ul'), picker = element('input');
  controls.className = 'student-calendar-controls';
  heading.className = 'student-calendar-heading';
  heading.setAttribute('aria-live', 'polite');
  grid.className = 'student-calendar-grid';
  details.className = 'student-calendar-details';
  details.setAttribute('aria-live', 'polite');
  legend.className = 'student-calendar-legend';
  picker.type = 'month';
  picker.min = '1900-01';
  picker.max = '9999-12';
  picker.setAttribute('aria-label','Calendar month and year');
  picker.addEventListener('change', () => {
    if (!picker.validity.valid || !picker.value) return;
    month = picker.value + '-01';
    load().catch(error => { status.textContent = error.message; });
  });
  controls.append(academicAction('Previous', () => step(-1)),picker,academicAction('Next', () => step(1)));
  for (const [type,label] of Object.entries(studentCalendarTypes)) {
    const key = element('li',label);
    key.dataset.event = type;
    legend.append(key);
  }
  content.replaceChildren(controls, heading,grid,legend,details);
  function step(amount) {
    const date = new Date(month+'T00:00:00Z');
    date.setUTCMonth(date.getUTCMonth()+amount);
    if (date.getUTCFullYear()<1900 || date.getUTCFullYear()>9999) return;
    month = date.toISOString().slice(0,10);
    return load();
  }
  async function load() {
    const current = ++sequence;
    const period = month;
    heading.textContent = studentMonthLabel.format(new Date(period+'T00:00:00Z'));
    picker.value = period.slice(0,7);
    grid.replaceChildren(element('span','Loading…'));
    details.replaceChildren();
    const data = await request('/api/student/calendar?month='+period);
    if (current!==sequence) return;
    events = studentMonthEvents(data);
    monthLoaded?.(data);
    if (!selected.startsWith(period.slice(0,7))) selected = events.keys().next().value || period;
    render();
  }
  function render() {
    grid.replaceChildren();
    const weekdays = ['Mon','Tue','Wed','Thu','Fri','Sat','Sun'];
    weekdays.forEach(day => grid.append(element('span',day)));
    const first = new Date(month+'T00:00:00Z');
    const leading = (first.getUTCDay()+6)%7;
    for (let i=0;i<leading;i++) {
      const blank = element('span');
      blank.setAttribute('aria-hidden','true');
      grid.append(blank);
    }
    const last = new Date(Date.UTC(first.getUTCFullYear(),first.getUTCMonth()+1,0)).getUTCDate();
    const order = ['absent','present','holiday','exam','class','deadline'];
    for (let day=1;day<=last;day++) {
      const date = academicDateOffset(month,day-1);
      const types = order.filter(type => events.get(date)?.some(item => item.type===type));
      const button = element('button',String(day));
      button.type='button';
      button.className='student-calendar-day';
      button.dataset.date=date;
      if (types[0]) button.dataset.event=types[0];
      if (date===campusToday()) button.setAttribute('aria-current','date');
      button.setAttribute('aria-label',[academicDayLabel(date),...types.map(type=>studentCalendarTypes[type])].join(', '));
      button.setAttribute('aria-pressed',String(date===selected));
      if (types.length>1) {
        const dots = element('span');
        dots.className='student-calendar-dots';
        dots.setAttribute('aria-hidden','true');
        for (const type of types.slice(1)) {
          const dot = element('i');
          dot.dataset.event=type;
          dots.append(dot);
        }
        button.append(dots);
      }
      button.addEventListener('click', () => {
        selected = date;
        grid.querySelector('[aria-pressed=true]')?.setAttribute('aria-pressed','false');
        button.setAttribute('aria-pressed','true');
        selectedDay?.();
        renderDay();
      });
      grid.append(button);
    }
    renderDay();
  }
  function renderDay() {
    details.replaceChildren(element(compact?'h5':'h4',academicDayLabel(selected)));
    const dayEvents = events.get(selected) || [];
    if (!dayEvents.length) details.append(element('p','No academic events on this date.'));
    const pending = openReports();
    for (const item of dayEvents) {
      const row = element('div');
      row.className='student-calendar-event';
      row.dataset.event=item.type;
      const description = element('div');
      description.append(element('strong',item.title),element('span',studentCalendarTypes[item.type]+' · '+item.detail));
      row.append(description);
      if (item.mark && report) {
        if (pending.has(item.mark.session_id)) row.append(element('span','Report open'));
        else row.append(academicAction('Report discrepancy', () => report(item.mark)));
      }
      details.append(row);
    }
  }
  return load;
}

function studentProfilePanel(content) {
  const summary = element('div'), edit = element('div');
  content.append(summary,edit);
  async function load() {
    const [profile,curriculum] = await Promise.all([request('/api/student/workspace-profile'),request('/api/student/curriculum')]);
    studentThemes(profile);
    const identity = element('div'), copy = element('div'), portrait = element('div');
    identity.className='student-identity';
    portrait.className='student-portrait';
    if (profile.has_photo) {
      const image = element('img');
      image.alt='Profile photo of '+profile.display_name;
      image.src='/api/student/workspace-profile/photo?v='+encodeURIComponent(profile.photo_version || '');
      portrait.append(image);
    } else {
      portrait.textContent=profile.display_name.trim().split(/\s+/).slice(0,2).map(name=>name[0]).join('').toUpperCase();
      portrait.setAttribute('aria-label','Profile initials');
    }
    const active = currentStudentTerm(groupStudentTerms(curriculum));
    copy.append(element('h4',profile.display_name),element('p',profile.program || 'Student'),
      element('p',active ? semesterLabel(active) + ' · ' + studentTermStatus(active) : profile.cohort || 'Academic profile pending'));
    identity.append(portrait,copy);
    const panels = element('div');
    panels.className='student-profile-grid';
    const about = element('article'), contact = element('article'), academic = element('article');
    about.append(element('h4','About me'),element('p',profile.bio || 'Add a short introduction about what you study and enjoy.'));
    contact.append(element('h4','Contact & personal details'),studentFacts([
      ['Email',profile.email],['Mobile',profile.mobile_number],['Date of birth',profile.date_of_birth && academicDayLabel(profile.date_of_birth)],
      ['Username',profile.login]
    ]));
    academic.append(element('h4','Academic identity'),studentFacts([
      ['Enrollment number',profile.enrollment_number],['Department',profile.department],['Cohort',profile.cohort],
      ['Current semester',active && semesterLabel(active)]
    ]));
    const controls = element('div');
    controls.className='academic-toolbar';
    controls.append(academicAction('Edit about me', () => {
      const form = academicEditor(edit,'Edit about me',['summary'],{summary:profile.bio},async values => {
        await mutate('/api/student/workspace-profile/bio',{bio:values.summary});
        await load();
      });
      form.elements.summary.required=false;
      form.elements.summary.maxLength=700;
      form.elements.summary.closest('label').firstChild.textContent='About me';
      revealEditor(edit);
    }),academicAction('Change photo', () => editPhoto()));
    panels.append(about,contact,academic);
    if (active) {
      const courses = element('article');
      courses.append(element('h4','Current subjects'));
      const list = element('ul');
      active.rows.forEach(course=>list.append(element('li',course.course)));
      courses.append(list,academicAction('View semester records',()=>studentGoTo('My academic profile')));
      panels.append(courses);
    }
    summary.replaceChildren(identity,controls,panels);
    edit.replaceChildren();
    function editPhoto() {
      const form = element('form'), label = element('label','JPEG or PNG up to 2 MB'), field = element('input');
      field.type='file';
      field.required=true;
      field.accept='image/jpeg,image/png';
      label.append(field);
      form.append(label,element('button','Save photo'));
      form.addEventListener('submit', event => {
        event.preventDefault();
        submit(form,async()=>{
          if (field.files[0].size>2*1024*1024) throw new Error('Choose a photo up to 2 MB.');
          await csrf();
          const body = new FormData();
          body.append('file',field.files[0]);
          await request('/api/student/workspace-profile/photo',{method:'POST',headers:{[token.headerName]:token.token},body});
          await load();
          status.textContent='Profile photo saved.';
        });
      });
      edit.replaceChildren(element('h4','Change photo'),form,academicAction('Close',()=>edit.replaceChildren()));
      if (profile.has_photo) edit.append(academicAction('Remove photo',async()=>{
        await mutate('/api/student/workspace-profile/photo',undefined,'DELETE');
        await load();
      }));
      revealEditor(edit);
    }
  }
  return load;
}

function studentFacts(entries) {
  const list = element('dl');
  for (const [label,value] of entries) list.append(element('dt',label),element('dd',value || 'Not provided'));
  return list;
}
function groupStudentTerms(rows) {
  const terms = new Map();
  for (const row of rows) {
    const code = row.term_code;
    if (!terms.has(code)) terms.set(code, {code,name:row.term,semester:row.semester_number,
      start:row.term_starts,end:row.term_ends,rows:[]});
    terms.get(code).rows.push(row);
  }
  return [...terms.values()].sort((a,b) => (b.start || '').localeCompare(a.start || ''));
}
function semesterLabel(term) {
  return term.semester ? 'Semester '+term.semester : term.name;
}
function studentTermStatus(term) {
  const today = campusToday();
  return term.end<today ? 'Completed term' : term.start>today ? 'Upcoming term' : 'Current term';
}
function currentStudentTerm(terms) {
  return terms.find(term => studentTermStatus(term)==='Current term')
    || terms.findLast(term => studentTermStatus(term)==='Upcoming term');
}
function studentTermPicker(container, terms, active, render) {
  const label = element('label','Semester');
  const select = element('select');
  select.className='student-semester-select';
  for (const term of terms) {
    const option = element('option',semesterLabel(term)+(term.semester ? ' · '+term.name : ''));
    option.value=term.code;
    select.append(option);
  }
  select.value=active?.code || terms[0].code;
  select.addEventListener('change',()=>render(terms.find(term=>term.code===select.value)));
  label.append(select);
  container.append(label);
  render(terms.find(term=>term.code===select.value));
}

function studentCurriculumPanel(content, enrollments) {
  return async () => {
    const terms = groupStudentTerms(await request('/api/student/curriculum'));
    content.replaceChildren();
    if (enrollments) content.append(element('p','Enrollments are the subjects assigned to you for a specific term. They determine which classes and exams appear in your timetable.'));
    if (!terms.length) {
      content.append(element('p','Your semester records will appear when the college assigns you courses.'));
      return;
    }
    const area = element('div');
    studentTermPicker(content,terms,currentStudentTerm(terms),term=>{
      area.replaceChildren(element('h4',semesterLabel(term)),element('p',studentTermStatus(term)
        +' · '+academicDayLabel(term.start)+' to '+academicDayLabel(term.end)));
      if (enrollments) {
        const rows = term.rows.map(row=>({...row,format:studentCourseKinds[row.course_kind] || 'Unspecified',
          enrollment:row.enrolled_from>campusToday()?'Upcoming':row.enrolled_until<campusToday()?'Past enrollment':'Active'}));
        renderTable(area.appendChild(element('div')),rows,null,{fields:['course','format','enrollment','enrolled_from','enrolled_until']});
        return;
      }
      const lanes = element('div');
      lanes.className='student-profile-grid';
      for (const [key,label] of [...Object.entries(studentCourseKinds),['','Other subjects']]) {
        const courses = term.rows.filter(row => (row.course_kind || '')===key);
        if (!courses.length) continue;
        const card = element('article'), list = element('ul');
        card.append(element('h4',label+' · '+courses.length));
        courses.forEach(course=>list.append(element('li',course.course)));
        card.append(list);
        lanes.append(card);
      }
      area.append(lanes);
    });
    content.append(area);
  };
}

function studentTimetablePanel(content) {
  let week = currentCampusWeek(), generation=0;
  const controls = element('div'), dates = element('p'), schedule = element('div'), upcoming = element('div');
  controls.className='academic-toolbar';
  schedule.className='student-week';
  upcoming.className='student-upcoming';
  controls.append(academicAction('Previous week',()=>step(-7)),
    academicAction('This week',()=>{week=currentCampusWeek(); return load();}),
    academicAction('Next week',()=>step(7)));
  content.append(controls,dates,schedule,upcoming);
  function step(days) {
    week=academicDateOffset(week,days);
    return load();
  }
  async function load() {
    const current=++generation, from=week;
    dates.textContent=academicDayLabel(from)+' to '+academicDayLabel(academicDateOffset(from,6))+' · IST';
    schedule.replaceChildren(element('p','Loading timetable…'));
    const [classes,exams,notices] = await Promise.all([
      request('/api/student/academic/timetable?week='+from),request('/api/student/exams'),request('/api/portal/notices')
    ]);
    if (generation!==current) return;
    schedule.replaceChildren();
    for (let offset=0;offset<7;offset++) {
      const date = academicDateOffset(from,offset);
      const lessons = classes.filter(row=>campusDateOf(row.starts_at)===date);
      if (offset>=5 && !lessons.length) continue;
      const day = element('div');
      day.className='student-week-day';
      const heading=element('h4',studentDayLabel.format(new Date(date+'T00:00:00Z')));
      day.append(heading);
      if (!lessons.length) day.append(element('p','No classes'));
      for (const lesson of lessons) {
        const card = element('div');
        card.className='student-lesson';
        const time=studentTimeLabel.format(new Date(lesson.starts_at))+' – '+studentTimeLabel.format(new Date(lesson.ends_at));
        const label={CANCELLED:'Cancelled',SUBMITTED:'Attendance submitted',SCHEDULED:'Awaiting attendance'};
        card.append(element('span',time),element('strong',lesson.course),element('span',lesson.room),
          element('span',lesson.instructor));
        if (lesson.state!=='SCHEDULED' || Date.parse(lesson.starts_at)<Date.now()) card.append(element('small',label[lesson.state]));
        if (['LEAVE','UNAVAILABLE'].includes(lesson.availability)) card.append(element('small','Instructor unavailable'));
        day.append(card);
      }
      schedule.append(day);
    }
    upcoming.replaceChildren(
      studentAgendaCard('Upcoming exams',exams.filter(exam=>exam.state==='SCHEDULED' && Date.parse(exam.starts_at)>Date.now())
        .sort((a,b)=>Date.parse(a.starts_at)-Date.parse(b.starts_at)).slice(0,5)
        .map(exam=>[exam.title,campusLabel(exam.starts_at)+' · '+exam.room]),'No upcoming exams.', 'Exam schedules'),
      studentAgendaCard('Practical submissions',notices.filter(item=>item.topic==='PRACTICAL' && item.event_on>=campusToday())
        .sort((a,b)=>a.event_on.localeCompare(b.event_on)).slice(0,5)
        .map(item=>[item.title,academicDayLabel(item.event_on)]),'No practical deadlines posted.', 'Academic bulletins')
    );
  }
  return load;
}

function studentAgendaCard(title, rows, emptyMessage, target) {
  const card=element('article');
  card.append(element('h4',title));
  if (!rows.length) card.append(element('p',emptyMessage));
  else {
    const list=element('ul');
    for (const [name,time] of rows) {
      const item=element('li');
      item.append(element('strong',name),element('span',time));
      list.append(item);
    }
    card.append(list);
  }
  card.append(academicAction('View '+target.toLowerCase(),()=>studentGoTo(target)));
  return card;
}

function studentAttendancePanel(content) {
  const calendar = element('div'), adviser = element('div'), history = element('div'), area = element('div'), totals = element('p');
  content.append(adviser,totals,calendar,area,element('h4','My discrepancy reports'),history);
  let open = new Set();
  const refresh = studentMonthCalendar(calendar,{report:openReport, openReports:()=>open,
    selectedDay:()=>area.replaceChildren(),
    monthLoaded:data=>{
      const present = data.attendance.filter(row=>row.mark==='PRESENT').length;
      totals.textContent = 'This month · Present in '+present+' classes · Absent in '+(data.attendance.length-present)+' classes';
    }});
  async function load() {
    const [reports,profile] = await Promise.all([
      request('/api/student/academic/reports'),request('/api/student/workspace-profile')
    ]);
    open = new Set(reports.filter(row=>row.decision==='OPEN').map(row=>row.session_id));
    adviser.className='student-adviser';
    adviser.replaceChildren(element('strong','Class adviser'),
      element('span',profile.advisor || 'Your college has not assigned an adviser.'));
    if (profile.advisor_email) adviser.append(studentContact(profile.advisor_email));
    renderTable(history,reports.map(row=>({...row,class_date:campusLabel(row.starts_at),
      reviewed:campusLabel(row.reviewed_at)})),null,{fields:['course','class_date','explanation','original_mark',
      'decision','corrected_mark','review_reason','reviewed'],emptyMessage:'No discrepancies reported.'});
    area.replaceChildren();
    await refresh();
  }
  function openReport(mark) {
    const id = crypto.randomUUID();
    const form = academicEditor(area,'Report attendance for '+mark.course,['summary'],{},async values=>{
      await mutate('/api/student/academic/sessions/'+mark.session_id+'/reports/'+id,
        {explanation:values.summary,markRevision:mark.revision});
      await load();
    });
    form.elements.summary.maxLength=1000;
    form.elements.summary.closest('label').firstChild.textContent='Why should this mark be reviewed?';
    revealEditor(area);
  }
  return load;
}
function studentContact(address) {
  const link=element('a',address);
  link.href='mailto:'+encodeURIComponent(address).replace('%40','@');
  return link;
}

function studentBulletinPanel(content) {
  return async () => {
    const bulletins = (await request('/api/portal/notices')).filter(notice=>notice.topic && notice.topic!=='GENERAL');
    content.replaceChildren();
    const filters=element('div'), feed=element('div'), label=element('label','Topic'), select=element('select');
    filters.className='academic-toolbar';
    for (const [value,name] of [['','All academic topics'],...Object.entries(noticeTopics).filter(([key])=>key!=='GENERAL')]) {
      const option=element('option',name);
      option.value=value;
      select.append(option);
    }
    label.append(select);
    filters.append(label);
    select.addEventListener('change',draw);
    content.append(filters,feed);
    function draw() {
      const filtered=bulletins.filter(notice=>!select.value || notice.topic===select.value);
      const scheduled=filtered.filter(notice=>notice.event_on && notice.event_on>=campusToday())
        .sort((a,b)=>a.event_on.localeCompare(b.event_on));
      const other=filtered.filter(notice=>!scheduled.includes(notice));
      feed.replaceChildren();
      if (!filtered.length) feed.append(element('p','No academic bulletins in this topic.'));
      if (scheduled.length) feed.append(element('h4','Upcoming events & deadlines'),...scheduled.map(noticeCard));
      if (other.length) feed.append(element('h4','Other academic updates'),...other.map(noticeCard));
    }
    draw();
  };
}

function studentResultsPanel(content) {
  const area = element('div'), editorArea = element('div');
  let selectedCode;
  return async function load() {
    const [results, requests] = await Promise.all([request('/api/student/results'),request('/api/student/services/requests')]);
    const pending = new Set(requests.filter(row=>['SUBMITTED','IN_REVIEW'].includes(row.state)).map(row=>row.exam_id));
    const terms = groupStudentTerms(results);
    editorArea.replaceChildren();
    content.replaceChildren();
    if (!terms.length) {
      content.append(element('p','No results have been published for you yet.'));
      return;
    }
    studentTermPicker(content,terms,terms.find(term=>term.code===selectedCode),term=>{
      selectedCode=term.code;
      editorArea.replaceChildren();
      area.replaceChildren(element('h4',semesterLabel(term)));
      const groups = new Map();
      for (const row of term.rows) {
        const assessment = row.title.startsWith(row.course+' · ') ? row.title.slice(row.course.length+3) : row.title;
        if (!groups.has(assessment)) groups.set(assessment,[]);
        groups.get(assessment).push({...row,subject:row.course,format:studentCourseKinds[row.course_kind] || 'Unspecified',
          exam_date:academicDayLabel(campusDateOf(row.starts_at)),
          outcome:row.outcome==='PASS'?'Pass':'Fail'});
      }
      for (const [assessment,rows] of groups) {
        const block=element('section');
        block.className='student-result-group';
        block.append(element('h5',assessment));
        renderTable(block.appendChild(element('div')),rows,row=>
          submitServiceRequest(editorArea,'REVALUATION',row.exam_id,row.title,load,['REVALUATION','RESULT_CORRECTION']),{
          fields:['subject','format','exam_date','score','max_score','pass_score','outcome'],
          actionLabel:row=>pending.has(row.exam_id)?null:'Request review'
        });
        area.append(block);
      }
    });
    content.append(editorArea,area);
  };
}
