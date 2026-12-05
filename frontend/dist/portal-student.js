const studentCourseKinds = {THEORY:'Theory', PRACTICAL:'Practical', PROJECT:'Project', HONOURS:'Honours', MINOR:'Minor'};
const studentCalendarTypes = {
  present:'Present', absent:'Absent', class:'Awaiting mark', holiday:'Festival holiday',
  exam:'Exam', deadline:'Deadline', event:'Academic event'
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
  const previousMonth = section.querySelector('input[type=month]')?.value;
  section.replaceChildren(element('h3','Overview'),element('p','Loading overview…'));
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
      noticesPanel.replaceChildren(element('h4','Latest notices'));
      paginatedNoticeCards(noticesPanel,notices);
    });
    noticesPanel.append(more);
  }
  schedule.className = 'student-calendar-card';
  schedule.append(element('h4','Academic calendar'));
  const calendar = schedule.appendChild(element('div'));
  columns.append(noticesPanel, schedule);
  section.replaceChildren(element('h3','Overview'), hero, links, columns);
  if (!section.isConnected) dashboard.append(section);
  const view=studentMonthCalendar(calendar,{compact:true});
  if (previousMonth) view.setMonth(previousMonth);
  await view.load();
}

function studentMonthEvents(data, types, offering, term) {
  const marks = new Map(data.attendance.map(mark => [mark.session_id, mark]));
  const events = new Map();
  function add(date, item) {
    if (!events.has(date)) events.set(date, []);
    events.get(date).push(item);
  }
  for (const lesson of data.classes) {
    if (!types.includes('present') || lesson.state === 'CANCELLED'
        || (term && lesson.term_code!==term) || (offering && lesson.offering_code!==offering)) continue;
    const mark = marks.get(lesson.id);
    const type = mark ? mark.mark.toLowerCase() : 'class';
    add(campusDateOf(lesson.starts_at), {type, title:lesson.course,
      mark:lesson.state==='SUBMITTED'?mark:null,
      detail:studentTimeLabel.format(new Date(lesson.starts_at))+' · '+lesson.room
        +(mark || lesson.state==='SUBMITTED' ? '' : Date.parse(lesson.starts_at)<Date.now()?' · Awaiting attendance':' · Planned')});
  }
  for (const exam of types.includes('exam') ? data.exams : []) {
    add(campusDateOf(exam.starts_at), {type:'exam',title:exam.title,
      detail:studentTimeLabel.format(new Date(exam.starts_at))+' · '+exam.room});
  }
  for (const holiday of types.includes('holiday') ? data.holidays : []) {
    add(holiday.event_on,{type:'holiday',title:holiday.title,detail:'Maharashtra festival holiday'});
  }
  for (const notice of types.includes('deadline') ? data.notices : []) {
    if (!['EXAM_FORMS','PRACTICAL','ACADEMIC_EVENT'].includes(notice.topic)) continue;
    add(notice.event_on, {type:notice.topic==='ACADEMIC_EVENT'?'event':'deadline',title:notice.title,
      detail:noticeTopics[notice.topic]});
  }
  return events;
}

function studentMonthCalendar(content, {compact = false, report, openReports = () => new Set(),
    selectedDay, period = () => ({}), offering = () => undefined, term=()=>undefined, canReport = () => true} = {}) {
  let month = campusToday().slice(0, 7) + '-01';
  let selected = campusToday(), sequence = 0, events = new Map(), previousData;
  const types=compact?['holiday','exam','deadline','event']:['absent','present','class'];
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
  for (const type of types) {
    const key = element('li',studentCalendarTypes[type]);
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
  async function load(quiet = false) {
    const current = ++sequence;
    const range=period();
    picker.min=range.start || '1900-01';
    picker.max=range.end || '9999-12';
    const firstMonth=picker.min+'-01', lastMonth=picker.max+'-01';
    if (month<firstMonth) month=firstMonth;
    if (month>lastMonth) month=lastMonth;
    const displayed = month;
    heading.textContent = studentMonthLabel.format(new Date(displayed+'T00:00:00Z'));
    picker.value = displayed.slice(0,7);
    if (!quiet) {
      grid.replaceChildren(element('span','Loading…'));
      details.replaceChildren();
    }
    const data = await request('/api/student/calendar?month='+displayed);
    if (current!==sequence) return;
    events = studentMonthEvents(data,types,offering(),term());
    const signature=JSON.stringify([displayed,[...events],[...openReports()]]);
    if (quiet && signature===previousData) return;
    previousData=signature;
    if (!selected.startsWith(displayed.slice(0,7))) {
      selected = [...events.keys()].sort((first,second)=>first.localeCompare(second))[0] || displayed;
    }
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
    for (let day=1;day<=last;day++) {
      const date = academicDateOffset(month,day-1);
      const dayTypes = types.filter(type => events.get(date)?.some(item => item.type===type));
      const button = element('button',String(day));
      button.type='button';
      button.className='student-calendar-day';
      button.dataset.date=date;
      if (dayTypes[0]) button.dataset.event=dayTypes[0];
      if (date===campusToday()) button.setAttribute('aria-current','date');
      button.setAttribute('aria-label',[academicDayLabel(date),...dayTypes.map(type=>studentCalendarTypes[type])].join(', '));
      button.setAttribute('aria-pressed',String(date===selected));
      if (dayTypes.length>1) {
        const dots = element('span');
        dots.className='student-calendar-dots';
        dots.setAttribute('aria-hidden','true');
        for (const type of dayTypes.slice(1)) {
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
      if (item.mark && report && canReport()) {
        if (pending.has(item.mark.session_id)) row.append(element('span','Report open'));
        else row.append(academicAction('Report discrepancy', () => report(item.mark)));
      }
      details.append(row);
    }
  }
  return {load,setMonth(date) { month=date.slice(0,7)+'-01'; }};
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
        void submit(form,async()=>{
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
  let term;
  const controls = element('div'), dates = element('p'), schedule = element('div'), upcoming = element('div');
  const semester=element('div');
  controls.className='academic-toolbar';
  schedule.className='student-week';
  upcoming.className='student-upcoming';
  controls.append(academicAction('Previous week',()=>step(-7)),
    academicAction('This week',()=>{return initialize(true);}),
    academicAction('Next week',()=>step(7)));
  content.append(semester,controls,dates,schedule,upcoming);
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
    const scopedClasses=term?classes.filter(row=>row.term_code===term.code):classes;
    schedule.replaceChildren();
    for (let offset=0;offset<7;offset++) {
      const date = academicDateOffset(from,offset);
      const lessons = scopedClasses.filter(row=>campusDateOf(row.starts_at)===date);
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
        if (studentCourseKinds[lesson.course_kind]) card.append(element('small',studentCourseKinds[lesson.course_kind]));
        if (lesson.state!=='SCHEDULED' || Date.parse(lesson.starts_at)<Date.now()) card.append(element('small',label[lesson.state]));
        if (['LEAVE','UNAVAILABLE'].includes(lesson.availability)) card.append(element('small','Instructor unavailable'));
        day.append(card);
      }
      schedule.append(day);
    }
    upcoming.replaceChildren(
      studentAgendaCard('Upcoming exams',exams.filter(exam=>(!term || exam.term_code===term.code)
          && exam.state==='SCHEDULED' && Date.parse(exam.starts_at)>Date.now())
        .sort((a,b)=>Date.parse(a.starts_at)-Date.parse(b.starts_at)).slice(0,5)
        .map(exam=>[exam.title,campusLabel(exam.starts_at)+' · '+exam.room]),'No upcoming exams.', 'Exam schedules'),
      studentAgendaCard('Practical submissions',notices.filter(item=>item.topic==='PRACTICAL' && item.event_on>=campusToday()
          && (!term || item.event_on<=term.end && item.event_on>=term.start))
        .sort((a,b)=>a.event_on.localeCompare(b.event_on)).slice(0,5)
        .map(item=>[item.title,academicDayLabel(item.event_on)]),'No practical deadlines posted.', 'Academic bulletins')
    );
  }
  async function initialize(reset = false) {
    const terms=groupStudentTerms(await request('/api/student/curriculum'));
    semester.replaceChildren();
    if (!terms.length) return load();
    const preferred=(reset?null:terms.find(item=>item.code===term?.code)) || currentStudentTerm(terms);
    let initial;
    studentTermPicker(semester,terms,preferred,selected=>{
      const changed=term?.code!==selected.code;
      term=selected;
      if (changed || reset && !initial) {
        const today=campusToday();
        const first=today>=term.start && today<=term.end?today:term.start;
        const weekday=new Date(first+'T00:00:00Z').getUTCDay();
        week=academicDateOffset(first,-((weekday+6)%7));
      }
      const loading=load();
      if (!initial) initial=loading;
      else loading.catch(error=>{status.textContent=error.message;});
    });
    return initial;
  }
  return initialize;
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
  const calendar = element('div'), adviser = element('div'), history = element('div'), area = element('div');
  const semester = element('div'), teachingDays=element('div'), courses = element('div');
  const summary = element('aside'), workspace = element('div');
  courses.className='academic-toolbar attendance-subjects';
  workspace.className='attendance-workspace';
  workspace.append(calendar,summary);
  teachingDays.className='student-teaching-days';
  content.append(adviser,semester,teachingDays,courses,workspace,area,element('h4','My discrepancy reports'),history);
  let open = new Set();
  let termCode, offeringCode='', selected, timer;
  const calendarView = studentMonthCalendar(calendar,{report:openReport, openReports:()=>open,
    selectedDay:()=>area.replaceChildren(),
    period:()=>({start:selected?.term_starts.slice(0,7),end:selected?.term_ends.slice(0,7)}),
    offering:()=>offeringCode,term:()=>termCode,canReport:()=>!selected?.archived});
  async function load() {
    clearTimeout(timer);
    const [reports,profile,stats] = await Promise.all([
      request('/api/student/academic/reports'),request('/api/student/workspace-profile'),request('/api/student/academic/attendance-summary')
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
    const terms=groupStudentTerms(stats);
    workspace.hidden=!terms.length;
    semester.replaceChildren();
    teachingDays.replaceChildren();
    courses.replaceChildren();
    if (!terms.length) {
      semester.append(element('p','Attendance will appear when you are enrolled in a subject.'));
      return;
    }
    studentTermPicker(semester,terms,terms.find(term=>term.code===termCode) || currentStudentTerm(terms),term=>{
      termCode=term.code;
      const rows=[allSubjectAttendance(term.rows),...term.rows];
      courses.replaceChildren(...rows.map(row=>{
        const button=academicAction(row.course,()=>choose(row));
        button.dataset.offering=row.offering_code;
        return button;
      }));
      choose(rows.find(row=>row.offering_code===offeringCode) || rows[0])
        .catch(error=>{status.textContent=error.message;});
    });
    timer=setTimeout(poll,5000);
  }
  async function choose(row) {
    if (selected?.term_code!==row.term_code) {
      const earlier=row.term_ends<campusToday();
      calendarView.setMonth(earlier && row.last_attendance_on?row.last_attendance_on:campusToday());
    }
    offeringCode=row.offering_code;
    selected=row;
    area.replaceChildren();
    courses.querySelectorAll('button').forEach(button=>button.setAttribute('aria-pressed',
      String(button.dataset.offering===offeringCode)));
    showAttendanceSummary(summary,row);
    showTeachingDays(row);
    await calendarView.load();
  }
  function showTeachingDays(row) {
    const total=row.planned_days, conducted=row.conducted_days;
    if(total==null || conducted==null) {
      teachingDays.replaceChildren(element('p','Restart the local app to load semester teaching-day totals.'));
      return;
    }
    teachingDays.replaceChildren(element('strong','Semester teaching days'),studentFacts([
      ['Planned',String(total)],['Conducted',String(conducted)],['Remaining',String(Math.max(0,total-conducted))]
    ]));
  }
  async function poll() {
    if (!content.isConnected || content.closest('[hidden]')) return;
    try {
      const stats=await request('/api/student/academic/attendance-summary');
      const rows=stats.filter(item=>item.term_code===termCode);
      const row=offeringCode?rows.find(item=>item.offering_code===offeringCode):rows.length?allSubjectAttendance(rows):null;
      if (row && JSON.stringify(row)!==JSON.stringify(selected)) {
        selected=row;
        showAttendanceSummary(summary,row);
        showTeachingDays(row);
      }
      await calendarView.load(true);
    } catch {
      // The next poll can recover a transient read failure.
    } finally {
      if (content.isConnected && !content.closest('[hidden]')) timer=setTimeout(poll,5000);
    }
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
function allSubjectAttendance(rows) {
  const total={...rows[0],offering_code:'',course:'All subjects'};
  for(const key of ['planned','conducted','present','absent']) total[key]=rows.reduce((sum,row)=>sum+row[key],0);
  total.last_attendance_on=rows.map(row=>row.last_attendance_on).filter(Boolean).sort().at(-1);
  return total;
}
function showAttendanceSummary(container,row) {
  const marks=element('p',row.present+' present · '+row.absent+' absent · '
    +Math.max(0,row.conducted-row.present-row.absent)+' awaiting mark');
  container.replaceChildren(element('h4',row.course),marks,
    attendanceRing('Of conducted classes',row.present,row.conducted),
    attendanceRing('Of all planned classes',row.present,row.planned));
  if (row.conducted) {
    const eligible=row.present*100>=75*row.conducted;
    container.append(element('p',eligible?'At or above the 75% attendance target so far.'
      :'Below the 75% attendance target so far.'));
  }
  if (row.archived) container.append(element('p','Archived semester'));
}
function attendanceRing(label,count,total) {
  const wrapper=element('div'), ring=element('div'), text=element('div');
  wrapper.className='attendance-ring-card';
  ring.className='attendance-ring';
  const ratio=total?100*count/total:0;
  ring.style.setProperty('--attendance-percent',Math.min(100,ratio)+'%');
  ring.append(element('strong',total?ratio.toFixed(1).replace(/\.0$/,'')+'%':'—'));
  text.append(element('strong',label),element('span',count+' of '+total+' classes'));
  wrapper.append(ring,text);
  return wrapper;
}
function studentContact(address) {
  const link=element('a',address);
  link.href='mailto:'+encodeURIComponent(address).replace('%40','@');
  return link;
}

function studentBulletinPanel(content) {
  return async () => {
    const bulletins = await request('/api/portal/academic-bulletins');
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
      renderTable(feed,filtered.map(notice=>({...notice,topic_name:noticeTopics[notice.topic]})),
        filtered.some(notice=>notice.attachment_name)?notice=>location.assign('/api/portal/notices/'+notice.id+'/attachment'):null,
        {fields:['title','topic_name','event_on','summary','approval_status'],emptyMessage:'No academic bulletins in this topic.',
          actionLabel:notice=>notice.attachment_name?'Download PDF':null});
    }
    draw();
  };
}

function studentExamTerms(curriculum,records) {
  const terms=groupStudentTerms(curriculum).map(term=>({...term,rows:[]}));
  for (const examTerm of groupStudentTerms(records)) {
    const term=terms.find(item=>item.code===examTerm.code);
    if (term) term.rows=examTerm.rows;
    else terms.push(examTerm);
  }
  return terms.sort((a,b)=>(b.start||'').localeCompare(a.start||''));
}

function studentExamSchedulePanel(content) {
  const details=element('div'), schedules=element('div');
  let selected;
  return async function load() {
    const [exams,backlog,curriculum]=await Promise.all([
      request('/api/student/exams'),request('/api/student/backlog-exams'),request('/api/student/curriculum')
    ]);
    const terms=studentExamTerms(curriculum,exams);
    content.replaceChildren();
    if (!terms.length) {
      content.append(element('p','Exam schedules will appear after the college publishes them for your courses.'));
      return;
    }
    const eligible=new Set(backlog.map(row=>row.id));
    studentTermPicker(content,terms,terms.find(term=>term.code===selected) || currentStudentTerm(terms),term=>{
      selected=term.code;
      details.replaceChildren();
      schedules.replaceChildren();
      const upcoming=term.rows.filter(row=>row.state==='SCHEDULED' && Date.parse(row.ends_at)>=Date.now())
        .sort((a,b)=>Date.parse(a.starts_at)-Date.parse(b.starts_at));
      const earlier=term.rows.filter(row=>!upcoming.includes(row));
      schedules.append(element('h4','Upcoming exams'));
      if (!upcoming.length) schedules.append(element('p','No upcoming exam timetable has been published for this semester.'));
      else showExams(upcoming);
      if (earlier.length) {
        schedules.append(element('h4','Earlier exams'));
        showExams(earlier);
      }
    });
    content.append(details,schedules);
    function showExams(rows) {
      const table=schedules.appendChild(element('div'));
      renderTable(table,rows.map(examScheduleRow).sort((a,b)=>a.label.localeCompare(b.label)
          || Date.parse(a.starts_at)-Date.parse(b.starts_at)),
      rows.some(row=>eligible.has(row.id))?row=>submitServiceRequest(details,'BACKLOG',row.id,row.title,load):null,{
        fields:examFields,groupBy:row=>row.label,
        actionLabel:row=>eligible.has(row.id)?'Register for backlog':null
      });
    }
  };
}

function studentResultsPanel(content) {
  const area = element('div'), editorArea = element('div');
  let selectedCode;
  return async function load() {
    const [results, requests, curriculum] = await Promise.all([
      request('/api/student/results'),request('/api/student/services/requests'),request('/api/student/curriculum')
    ]);
    const pending = new Set(requests.filter(row=>['SUBMITTED','IN_REVIEW'].includes(row.state)).map(row=>row.exam_id));
    const terms = studentExamTerms(curriculum,results);
    editorArea.replaceChildren();
    content.replaceChildren();
    if (!terms.length) {
      content.append(element('p','No results have been published for you yet.'));
      return;
    }
    studentTermPicker(content,terms,terms.find(term=>term.code===selectedCode) || currentStudentTerm(terms),term=>{
      selectedCode=term.code;
      editorArea.replaceChildren();
      area.replaceChildren(element('h4',semesterLabel(term)));
      if (!term.rows.length) area.append(element('p','No results have been published for this semester.'));
      const groups = new Map();
      for (const row of term.rows) {
        const namedAssessment=row.title.startsWith(row.course+' · ') ? row.title.slice(row.course.length+3) : row.title;
        const assessment = row.assessment==='OTHER' ? namedAssessment : examAssessments[row.assessment];
        if (!groups.has(assessment)) groups.set(assessment,[]);
        groups.get(assessment).push({...row,subject:row.course,
          exam_date:academicDayLabel(campusDateOf(row.starts_at)),
          outcome:{PASS:'Pass',FAIL:'Fail',ABSENT:'Absent'}[row.outcome]});
      }
      const order=Object.values(examAssessments).slice(0,-1);
      const sortable=label=>order.includes(label)?order.indexOf(label):order.length;
      for (const [assessment,rows] of [...groups].sort(([a],[b])=>sortable(a)-sortable(b))) {
        const block=element('section');
        block.className='student-result-group';
        block.append(element('h5',assessment));
        renderTable(block.appendChild(element('div')),rows,row=>
          submitServiceRequest(editorArea,'REVALUATION',row.exam_id,row.title,load,['REVALUATION','RESULT_CORRECTION']),{
          fields:['subject','instructor','exam_date','score','max_score','pass_score','outcome'],
          actionLabel:row=>pending.has(row.exam_id)?null:'Request review'
        });
        area.append(block);
      }
    });
    content.append(editorArea,area);
  };
}
