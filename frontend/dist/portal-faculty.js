function facultyProfilePanel(content) {
  const api='/api/faculty/workspace-profile';
  const fields={bio:'About me',interests:'Interests and hobbies',publications:'Publications',research:'Research papers',patents:'Patents'};
  return async function load() {
    const profile=await request(api);
    const portrait=element('div'), card=element('div'), details=element('div'), formArea=element('div');
    card.className='faculty-profile-card';portrait.className='faculty-portrait';
    if (profile.has_photo) {
      const photo=element('img');
      photo.alt=profile.display_name;
      photo.src=api+'/photo?v='+encodeURIComponent(profile.photo_version);
      portrait.append(photo);
    } else portrait.textContent=profile.display_name.split(/\s+/).slice(0,2).map(word=>word[0]).join('');
    const identity=element('div');
    identity.append(element('h4',profile.display_name),studentFacts([
      ['Department',profile.department],['Username',profile.login]
    ]));
    const actions=element('div');actions.className='academic-toolbar';
    actions.append(academicAction('Edit profile',edit),academicAction('Change photo',photoEditor));
    card.append(portrait,identity);identity.append(actions);
    for (const [key,label] of Object.entries(fields)) {
      const block=element('article');
      block.append(element('h4',label),element('p',profile[key] || 'No details added.'));
      details.append(block);
    }
    details.className='faculty-profile-details';
    content.replaceChildren(card,formArea,details);
    function edit() {
      const form=academicEditor(formArea,'Edit faculty profile',Object.keys(fields),profile,async values=>{
        await mutate(api,values);
        await load();
      });
      for (const [key,label] of Object.entries(fields)) {
        const input=form.elements[key], textarea=element('textarea');
        textarea.name=key;textarea.value=input.value;
        textarea.maxLength=key==='bio'?2000:key==='interests'?1000:4000;
        input.parentElement.firstChild.textContent=label;
        input.replaceWith(textarea);
      }
      revealEditor(formArea);
    }
    function photoEditor() {
      const form=element('form'), label=element('label','JPEG or PNG up to 2 MB'), file=element('input');
      file.type='file';file.accept='image/jpeg,image/png';file.required=true;
      label.append(file);form.append(label,element('button','Save photo'));
      form.addEventListener('submit',event=>{
        event.preventDefault();
        void submit(form,async()=>{
          await csrf();
          const data=new FormData();data.append('file',file.files[0]);
          await request(api+'/photo',{method:'POST',headers:{[token.headerName]:token.token},body:data});
          await load();
        });
      });
      formArea.replaceChildren(element('h4','Profile photo'),form,
        academicAction('Cancel',()=>formArea.replaceChildren()));
      if (profile.has_photo) formArea.append(academicAction('Remove photo',async()=>{
        await mutate(api+'/photo',undefined,'DELETE');
        await load();
      }));
      revealEditor(formArea);
    }
  };
}

function facultyTeachingPanel(content) {
  return async ()=>{
    const rows=await request('/api/faculty/dashboard');
    rows.sort((a,b)=>a.department.localeCompare(b.department) || a.semester_number-b.semester_number
      || a.term.localeCompare(b.term) || a.name.localeCompare(b.name));
    renderTable(content,rows,null,{
      fields:['name','cohort','starts_on','ends_on'],
      groupBy:row=>[row.department,row.semester_number?'Semester '+row.semester_number:null,row.term].filter(Boolean).join(' · '),
      groupBeforeColumns:true,emptyMessage:'No active teaching assignments.'
    });
  };
}

function facultyAttendancePanel(content) {
  const api='/api/faculty/academic';
  const filters=element('div'), monthControls=element('div'), monthPicker=element('input');
  const modes=element('div'), studentFilter=element('div'), calendar=element('div'), details=element('div');
  const layout=element('div'), feedback=element('p'), browsing=element('div'), registerView=element('div');
  filters.className='academic-toolbar directory-filters';monthControls.className='academic-toolbar';
  modes.className='portal-subnav';calendar.className='student-calendar-grid';
  layout.className='faculty-attendance-layout';feedback.setAttribute('role','status');
  monthPicker.type='month';monthPicker.setAttribute('aria-label','Attendance month');
  monthControls.append(academicAction('Previous month',()=>moveMonth(-1)),monthPicker,
    academicAction('Next month',()=>moveMonth(1)));
  layout.append(calendar,details);
  browsing.append(filters,modes,studentFilter,monthControls,feedback,layout);
  registerView.className='faculty-register-view';
  registerView.hidden=true;
  content.append(browsing,registerView);
  let month=campusToday().slice(0,7), day=campusToday(), offering, student='', mode='date';
  let data={sessions:[],roster:[]}, monthRequest=0, registerRequest=0, registerTimer;
  const byDate=academicAction('By class date',()=>chooseMode('date'));
  const byStudent=academicAction('By student',()=>chooseMode('student'));
  modes.append(byDate,byStudent);
  monthPicker.addEventListener('change',()=>{if(monthPicker.value) changeMonth(monthPicker.value).catch(showError);});
  function showError(error) {feedback.textContent=error.message;}
  function picker(label,items,selected,changed) {
    const wrapper=element('label',label), select=element('select');
    select.setAttribute('aria-label',label);
    for (const [value,name] of items) {
      const option=element('option',name);option.value=value;select.append(option);
    }
    select.value=selected;
    select.addEventListener('change',()=>changed(select.value));
    wrapper.append(select);
    return wrapper;
  }
  return async function load() {
    const assignments=await request('/api/faculty/dashboard');
    if (!assignments.length) {
      filters.replaceChildren(element('p','No active teaching assignments.'));
      [modes,studentFilter,monthControls,layout].forEach(node=>{node.hidden=true;});
      return;
    }
    [modes,monthControls,layout].forEach(node=>{node.hidden=false;});
    const departments=[...new Set(assignments.map(row=>row.department))]
      .sort((first,second)=>first.localeCompare(second,'en-IN'));
    const selected=assignments.find(row=>row.code===offering?.code);
    setDepartment(selected?.department || departments[0],selected?.code);
    function setDepartment(department,code) {
      const subjects=assignments.filter(row=>row.department===department);
      const next=subjects.find(row=>row.code===code) || subjects[0];
      filters.replaceChildren(
        picker('Department',departments.map(item=>[item,item]),department,value=>setDepartment(value)),
        picker('Subject and class',subjects.map(row=>[row.code,[row.name,row.semester_number?'Semester '+row.semester_number:row.term,
          row.cohort].join(' · ')]),next.code,value=>setDepartment(department,value)));
      if (offering?.code!==next.code) {
        const today=campusToday();
        day=today<next.starts_on?next.starts_on:today>next.ends_on?next.ends_on:today;
        month=day.slice(0,7);
      }
      offering=next;
      loadMonth().catch(showError);
    }
  };
  function moveMonth(step) {
    const date=new Date(month+'-01T00:00:00Z');
    date.setUTCMonth(date.getUTCMonth()+step);
    return changeMonth(date.toISOString().slice(0,7));
  }
  function changeMonth(next) {
    month=next;
    day=campusToday().startsWith(month)?campusToday():month+'-01';
    return loadMonth();
  }
  async function loadMonth() {
    const current=++monthRequest;
    registerRequest++;
    clearTimeout(registerTimer);
    monthPicker.value=month;
    feedback.textContent='Loading attendance…';
    details.replaceChildren();calendar.replaceChildren();
    const result=await request(api+'/attendance-calendar?offering='+encodeURIComponent(offering.code)+'&month='+month+'-01');
    if (current!==monthRequest) return;
    data=result;feedback.textContent='';
    if (!data.sessions.some(session=>session.day===day) && !campusToday().startsWith(month)) {
      day=data.sessions[0]?.day || day;
    }
    chooseMode(mode);
  }
  function chooseMode(value) {
    mode=value;
    byDate.setAttribute('aria-pressed',String(mode==='date'));
    byStudent.setAttribute('aria-pressed',String(mode==='student'));
    studentFilter.hidden=mode==='date';
    if (mode==='student') {
      const students=[...new Map(data.roster.map(row=>[row.student_id,row])).values()];
      if (!students.some(row=>row.student_id===student)) student=students[0]?.student_id || '';
      studentFilter.replaceChildren(students.length
        ?picker('Student',students.map(row=>[row.student_id,[row.enrollment_number,row.student].filter(Boolean).join(' · ')]),
          student,id=>{student=id;showDay();})
        :element('p','No students on the registers this month.'));
    }
    showDay();
  }
  function renderCalendar() {
    const first=new Date(month+'-01T00:00:00Z'), leading=(first.getUTCDay()+6)%7;
    const days=new Date(Date.UTC(first.getUTCFullYear(),first.getUTCMonth()+1,0)).getUTCDate();
    calendar.replaceChildren(...['Mon','Tue','Wed','Thu','Fri','Sat','Sun'].map(label=>element('span',label)));
    for (let i=0;i<leading;i++) calendar.append(element('span'));
    const byDay=Map.groupBy(data.sessions,session=>session.day);
    for (let n=1;n<=days;n++) {
      const date=month+'-'+String(n).padStart(2,'0');
      const sessions=byDay.get(date) || [];
      const codes=new Set(sessions.map(session=>session.id));
      const marks=mode==='student'?data.roster.filter(row=>row.student_id===student && codes.has(row.session_id)).map(row=>row.mark):[];
      const recorded=marks.filter(Boolean);
      const summary=mode==='student'?(recorded.length?recorded.map(mark=>mark.toLowerCase()).join(', '):'')
        :(sessions.length?sessions.length+' class'+(sessions.length===1?'':'es'):'');
      const button=element('button',String(n));
      button.type='button';button.className='student-calendar-day';
      button.setAttribute('aria-label',[academicDayLabel(date),summary].filter(Boolean).join(', '));
      button.setAttribute('aria-pressed',String(date===day));
      if (summary) {
        button.dataset.event=marks.includes('ABSENT')?'absent':marks.includes('PRESENT')?'present':'class';
        const caption=mode==='student' && new Set(recorded).size>1?'Mixed':mode==='student'?recorded[0].toLowerCase():summary;
        button.append(element('small',caption));
      }
      button.addEventListener('click',()=>{
        day=date;
        showDay();
        if (mode==='date' && sessions.length) showRegister(sessions);
        else calendar.querySelector('[aria-pressed=true]')?.focus();
      });
      calendar.append(button);
    }
  }
  function showDay() {
    registerRequest++;
    clearTimeout(registerTimer);
    registerView.hidden=true;
    browsing.hidden=false;
    renderCalendar();
    const sessions=data.sessions.filter(session=>session.day===day);
    details.replaceChildren(element('h4',academicDayLabel(day)));
    if (!sessions.length) {
      details.append(element('p','No class scheduled for this date.'));
      return;
    }
    if (mode==='student') {
      const marks=data.roster.filter(row=>row.student_id===student);
      for (const session of sessions) {
        const mark=marks.find(row=>row.session_id===session.id)?.mark;
        details.append(element('p',campusLabel(session.starts_at)+' · '+(mark?mark.toLowerCase():'No recorded mark')));
      }
      return;
    }
    details.append(academicAction('Open class register',()=>showRegister(sessions)));
  }
  function showRegister(sessions) {
    const back=academicAction('Back to calendar',()=>{
      showDay();
      calendar.querySelector('[aria-pressed=true]')?.focus();
    });
    const register=element('div');
    const toolbar=element('div');
    toolbar.className='academic-toolbar';
    toolbar.append(back);
    if (sessions.length>1) toolbar.append(picker('Class session',
      sessions.map(row=>[row.id,campusLabel(row.starts_at)+' · '+row.room]),sessions[0].id,
      id=>openRegister(sessions.find(row=>row.id===id),register).catch(error=>register.replaceChildren(element('p',error.message)))));
    registerView.replaceChildren(toolbar,element('h4',offering.name+' · '+academicDayLabel(day)),register);
    browsing.hidden=true;
    registerView.hidden=false;
    back.focus();
    openRegister(sessions[0],register).catch(error=>register.replaceChildren(element('p',error.message)));
  }
  async function openRegister(session,area) {
    clearTimeout(registerTimer);
    const sequence=++registerRequest;
    const url=api+'/sessions/'+session.id+'/register';
    area.replaceChildren(element('p','Loading class register…'));
    const record=await request(url);
    if (sequence!==registerRequest || !area.isConnected) return;
    data.roster=data.roster.filter(row=>row.session_id!==session.id)
      .concat(record.students.map(row=>({...row,session_id:session.id})));
    const reload=()=>openRegister(session,area);
    showFacultyClassRegister(area,session,record,url,reload,studentRow=>{
      const mark=data.roster.find(row=>row.session_id===session.id && row.student_id===studentRow.student_id);
      if(mark) mark.mark=studentRow.mark;
    });
    if (!record.archived && record.state==='SCHEDULED') {
      const start=Date.parse(session.starts_at), end=Date.parse(session.ends_at);
      const now=Date.now(), refreshAt=!record.started?start+1000:end+12000;
      const delay=refreshAt-now;
      const boundary=record.started?end:start;
      if (delay>0 && delay<2147483647 && boundary>=now-12000) {
        registerTimer=setTimeout(()=>{
          if (area.isConnected && !area.closest('[hidden]') && sequence===registerRequest) {
            reload().catch(showError);
          }
        },delay);
      }
    }
  }
}

function showFacultyClassRegister(area,session,record,url,reload,onMark) {
  const header=element('div'), roster=element('div');
  header.className='academic-toolbar';
  header.append(element('p',campusLabel(session.starts_at)+' · '+session.room),academicAction('Refresh register',reload));
  area.replaceChildren(header,roster);
  if (!record.archived && record.started && record.state==='SCHEDULED' && !record.confirmed && record.students.length) {
    const feedback=element('p');
    feedback.setAttribute('role','status');
    const confirmation=academicAction('Confirm class took place',async()=>{
      confirmation.disabled=true;
      feedback.textContent='';
      try {
        await mutate(url.replace(/\/register$/,'/attendance-confirmation'),{revision:record.revision});
        await reload();
      } catch(error) {
        feedback.textContent=error.message;
        confirmation.disabled=false;
      }
    });
    const controls=element('div');
    controls.className='academic-toolbar';
    controls.append(confirmation,feedback);
    roster.before(controls);
  }
  if (!record.students.length) {
    roster.append(element('p','No students on this register.'));
  } else {
    facultyRegister(roster,record,url,session.ends_at,reload,onMark);
  }
}

function facultyRegister(container,record,url,endsAt,reload,onMark) {
  const corrected=record.state==='SUBMITTED';
  const editable=record.started && !record.archived && (corrected || (record.state==='SCHEDULED' && record.confirmed));
  const help=record.archived?'This semester’s register is archived.':!record.started?'Marking opens when the class starts.'
    :corrected?'Choose a new mark, enter a reason, then save the correction.'
    :record.state==='CANCELLED'?'This class was cancelled.'
    :!record.confirmed?'Confirm that this class is running or took place to start marking attendance.':
      'Choose Present or Absent. You can add a note when changing a saved mark. '
      +(Date.parse(endsAt)>Date.now()?'Unmarked students are marked absent after the class ends.':'Review any unmarked students before finalizing.');
  const search=element('input'), count=element('p'), list=element('div'), pages=element('nav'), feedback=element('p');
  const toolbar=element('div');toolbar.className='academic-toolbar';
  list.className='faculty-register-rows';feedback.setAttribute('role','status');
  search.type='search';search.placeholder='Find a student';search.setAttribute('aria-label','Find a student');
  const finish=academicAction('Finalize register',async()=>{
    finalizing=true;updateFinish();
    refreshControls.forEach(update=>update());
    try {
      await mutate(url,{revision:record.revision,marks:Object.fromEntries(record.students.map(row=>[row.student_id,row.mark]))});
      await reload();
    } finally {
      finalizing=false;updateFinish();
      refreshControls.forEach(update=>update());
    }
  });
  const canFinalize=editable && !corrected;
  let saving=0, finalizing=false;
  const refreshControls=new Map();
  const drafts=new Map();
  function updateFinish() {
    finish.disabled=Boolean(saving) || finalizing || record.students.some(row=>!row.mark);
  }
  function draw() {
    const query=search.value.trim().toLowerCase();
    const students=record.students.filter(row=>[row.student,row.enrollment_number]
      .some(value=>value?.toLowerCase().includes(query)));
    pageRecords(pages,students,(rows,offset)=>{
      count.textContent=rows.length?`${offset+1}–${offset+rows.length} of ${students.length} students`:'No matching students';
      refreshControls.clear();
      list.replaceChildren(...rows.map(renderStudent));
    });
  }
  function renderStudent(student) {
    const row=element('div'), identity=element('div');
    row.className='faculty-register-row';
    identity.className='attendance-identity';
    identity.append(element('strong',student.student),element('small',student.enrollment_number || ''));
    const controls=element('div'), present=element('button','Present'), absent=element('button','Absent');
    controls.className='attendance-segments';
    controls.setAttribute('role','group');
    controls.setAttribute('aria-label','Attendance for '+student.student);
    const options=[[present,'PRESENT','✓'],[absent,'ABSENT','−']];
    for (const [button,value,symbol] of options) {
      const icon=element('span',symbol);
      icon.setAttribute('aria-hidden','true');
      button.prepend(icon);
      button.type='button';
      button.dataset.value=value;
    }
    controls.append(present,absent);
    const draft=drafts.get(student.student_id) || {mark:null,note:''};
    const noteArea=element('div'), note=element('input'), actions=element('div');
    noteArea.className='attendance-note';
    note.type='text';
    note.maxLength=500;
    note.value=draft.note;
    note.placeholder=corrected?'Reason for correction':'Optional note for a change';
    note.setAttribute('aria-label',note.placeholder+' for '+student.student);
    const save=element('button','Save'), cancel=element('button','Cancel'), savedLabel=element('small');
    save.type=cancel.type='button';
    actions.className='attendance-note-actions';
    actions.append(save,cancel);
    noteArea.append(savedLabel,note,actions);
    function resetDraft() {
      draft.mark=null;
      draft.note='';
      note.value='';
      drafts.delete(student.student_id);
    }
    let startX, pointer, draggedAt=-Infinity;
    function update() {
      const busy=finalizing || Boolean(student.saving);
      for (const [button,value] of options) {
        button.setAttribute('aria-pressed',String(value===(draft.mark ?? student.mark)));
        button.disabled=!editable || busy;
      }
      noteArea.hidden=!editable || (corrected ? !draft.mark : !student.mark);
      savedLabel.hidden=!corrected;
      savedLabel.textContent='Saved: '+(student.mark==='PRESENT'?'Present':'Absent');
      actions.hidden=!corrected;
      note.disabled=busy;
      if (note.value!==draft.note) note.value=draft.note;
      save.disabled=busy || !draft.note.trim();
      cancel.disabled=busy;
    }
    note.addEventListener('input',()=>{
      draft.note=note.value;
      drafts.set(student.student_id,draft);
      update();
    });
    function choose(value) {
      if (!editable || finalizing || student.saving) return;
      if (!corrected) {
        void mark(value);
        return;
      }
      if (student.mark===value) resetDraft();
      else {
        draft.mark=value;
        drafts.set(student.student_id,draft);
      }
      update();
      if (draft.mark) note.focus();
    }
    async function mark(value) {
      if(!editable || finalizing || student.saving || student.mark===value) return;
      const reason=draft.note.trim() || null;
      if(corrected && !reason) return;
      if(reason?.length>500) {feedback.textContent='Use 500 characters or fewer for the correction reason.';return;}
      student.saving=true;saving++;update();updateFinish();feedback.textContent='';
      let saved=false;
      try {
        await mutate(url.replace(/\/register$/,'/marks/')+student.student_id,{mark:value,revision:student.revision ?? null,reason});
        student.mark=value;
        student.revision=student.revision==null?0:student.revision+1;
        record.revision++;
        onMark(student);
        resetDraft();
        saved=true;
        if (corrected) feedback.textContent='Correction saved for '+student.student+'.';
      } catch(error) {
        feedback.textContent=error.message;
      } finally {
        student.saving=false;saving--;refreshControls.get(student.student_id)?.();updateFinish();
        if (corrected && saved) (value==='PRESENT'?present:absent).focus();
      }
    }
    for (const [button,value] of options) button.addEventListener('click',event=>{
      if (event.detail===0 || performance.now()-draggedAt>=400) choose(value);
    });
    save.addEventListener('click',()=>{ if (draft.mark && !save.disabled) void mark(draft.mark); });
    note.addEventListener('keydown', event=>{
      if (event.key==='Enter' && corrected) save.click();
    });
    cancel.addEventListener('click',()=>{
      resetDraft();
      update();
      (student.mark==='PRESENT'?present:absent).focus();
    });
    controls.addEventListener('pointerdown',event=>{
      if(!editable || event.button!==0) return;
      startX=event.clientX;pointer=event.pointerId;
    });
    controls.addEventListener('pointercancel',()=>{startX=undefined;pointer=undefined;});
    controls.addEventListener('pointerup',event=>{
      if(pointer!==event.pointerId || startX===undefined) return;
      const shift=event.clientX-startX;
      startX=undefined;pointer=undefined;
      if(Math.abs(shift)<20) return;
      draggedAt=performance.now();
      choose(shift<0?'PRESENT':'ABSENT');
    });
    update();
    refreshControls.set(student.student_id,update);
    row.append(identity,controls,noteArea);
    return row;
  }
  search.addEventListener('input',draw);
  toolbar.append(search,count);
  container.append(element('p',help),toolbar,list,pages,feedback);
  if (canFinalize) container.append(finish);
  draw();
  updateFinish();
}

function facultyExamDutyPanel(content) {
  return async ()=>{
    const rows=(await request('/api/faculty/exam-duties')).map(examScheduleRow);
    renderTable(content,rows,null,{
      fields:['subject','exam_day','start_time','end_time','location','cohort','exam_status'],
      groupBy:row=>[row.label,row.department,row.semester_number?'Semester '+row.semester_number:null].filter(Boolean).join(' · '),
      groupBeforeColumns:true,emptyMessage:'No published invigilation duties have been assigned.'
    });
  };
}
