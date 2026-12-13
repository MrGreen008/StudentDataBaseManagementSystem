function portalSubpanels(content, choices) {
  const navigation=element('div'), panels=element('div');
  navigation.className='portal-subnav';
  content.append(navigation,panels);
  let selected=0, refresh;
  const buttons=Object.entries(choices).map(([title,setup],index)=>{
    const button=element('button',title);
    button.type='button';
    button.addEventListener('click',()=>{
      selected=index;
      activate().catch(error=>{status.textContent=error.message;});
    });
    navigation.append(button);
    return {button,setup};
  });
  function activate() {
    buttons.forEach(({button},index)=>button.setAttribute('aria-pressed',String(index===selected)));
    const panel=element('div');
    panels.replaceChildren(panel);
    refresh=buttons[selected].setup(panel);
    return refresh();
  }
  return ()=>refresh ? refresh() : activate();
}

function staffAccessPanel(content) {
  const filters=element('div'), area=element('div'), list=element('div');
  const selection={state:'PENDING'};
  content.append(filters,area,list);
  async function load() {
    area.replaceChildren();
    const data=await request('/api/admin/staff-access');
    const rows=data.map(row=>({...row,submitted:campusLabel(row.created_at)}));
    directoryFilters(filters,rows,[
      {key:'state',label:'Status',labels:{PENDING:'Pending',APPROVED:'Approved',DECLINED:'Declined'}},
      {key:'role',label:'Role',labels:{FACULTY:'Faculty',ADMIN:'Administrator'}}
    ],selection,visible=>renderTable(list,visible,review,{
      fields:['display_name','login','email','mobile_number','role','submitted','state','decision_message'],
      actionLabel:row=>row.state==='PENDING'?'Review':null,
      emptyMessage:'No access requests match these filters.',paginate:true
    }));
  }
  function review(row) {
    const form=element('form'), decision=element('label','Decision'), select=element('select');
    const note=element('label','Message to applicant'), message=element('textarea');
    for (const [value,label] of [['','Choose a decision'],['approve','Approve'],['decline','Decline']]) {
      const option=element('option',label);option.value=value;select.append(option);
    }
    select.setAttribute('aria-label','Decision');
    select.required=true;
    message.maxLength=1000;
    select.addEventListener('change',()=>{message.required=select.value==='decline';});
    decision.append(select);note.append(message);
    form.append(decision,note,element('button','Send decision'));
    form.addEventListener('submit',event=>{
      event.preventDefault();
      void submit(form,async()=>{
        const approved=select.value==='approve';
        await mutate('/api/admin/staff-access/'+row.id+'/decision',{approved,message:message.value.trim()},'POST');
        await load();
        status.textContent=approved?'Approved. Sign-in details emailed.':'Declined. Decision emailed.';
      });
    });
    area.replaceChildren(element('h4','Review '+row.display_name),form,
      academicAction('Cancel',()=>area.replaceChildren()));
    revealEditor(area);
    select.focus();
  }
  return load;
}

function staffAvailabilityPanel(content,account) {
  const api='/api/'+account.role.toLowerCase()+'/availability';
  const student=account.role==='STUDENT';
  const admin=account.role==='ADMIN';
  const controls=element('div'), area=element('div'), list=element('div'), history=element('div'), requests=element('div');
  controls.className='staff-punch-toolbar';
  const labels={
    CONFIRMATION_PENDING:'Confirmation starts at 10 am',AVAILABLE:'Checked in',
    CHECKED_OUT:'Checked out',WINDOW_ENDED:'Expected hours ended',
    UNAVAILABLE:'Unavailable today',NOT_CONFIRMED:'No check-in today'
  };
  const dateTime=value=>value?campusLabel(value):null;
  const until=value=>value?value.slice(0,5)+' IST':null;
  let signature, historySignature, requestSignature, historyStaff='';
  async function load() {
    const rows=await request(api);
    const next=JSON.stringify(rows);
    if (signature!==next) {
      signature=next;
      renderTable(list,rows.map(row=>({...row,
        status:labels[row.availability],expected_until:until(row.available_until),
        checked_in:dateTime(row.checked_in_at),checked_out:dateTime(row.checked_out_at)
      })),admin?row=>{
        historyStaff=row.id;
        historySignature=undefined;
        recordedPanel.open=true;
        load().catch(error=>{status.textContent=error.message;});
        recordedPanel.scrollIntoView({block:'nearest'});
      }:null,{
        fields:['display_name',...(student?['subjects']:['role','department_code']),
          'status','checked_in','expected_until','checked_out'],
        emptyMessage:student?'No faculty are linked to your current classes or adviser record.':'No active staff to display.',
        actionLabel:'View history',paginate:true
      });
    }
    if (!student) {
      const selectedStaff=historyStaff;
      const [punches,recorded]=await Promise.all([request(api+'/requests'),
        request(api+'/history'+(selectedStaff?'/'+selectedStaff:''))]);
      if(JSON.stringify(punches)!==requestSignature) {
        requestSignature=JSON.stringify(punches);
        renderTable(requests,punches.map(row=>({...row,requested_time:dateTime(row.occurred_at),
          punch:row.punch==='CHECK_IN'?'Check-in':'Check-out',expected_until:until(row.available_until)})),
          admin?review:null,{fields:['display_name','punch','requested_time','expected_until','reason','state','decision_note'],
            actionLabel:row=>row.state==='PENDING' && row.account_id!==account.id?'Review':null});
      }
      if(selectedStaff===historyStaff && JSON.stringify(recorded)!==historySignature) {
        historySignature=JSON.stringify(recorded);
        const staff=rows.find(row=>row.id===historyStaff);
        historyLabel.textContent=staff?'Check-in history · '+staff.display_name:'My check-in history';
        renderTable(history,recorded.map(row=>({...row,checked_in:dateTime(row.checked_in_at),
          checked_out:dateTime(row.checked_out_at),expected_until:until(row.available_until)
        })),null,{fields:['campus_date','checked_in','expected_until','checked_out']});
      }
    }
  }
  content.append(element('p',student?'Check-ins for your instructors and adviser are shown from 10 am IST.':
    'When the attendance bridge is connected, device punches appear after sync. If a punch is still missing after 30 minutes, send a manual request for administrator approval.'),
    controls,area,list);
  const timer=setInterval(()=>{
    if (!content.isConnected) {clearInterval(timer);return;}
    if (!content.closest('[hidden]')) load().catch(()=>{});
  },15000);
  const refresh=academicAction('Refresh availability',load);
  if (student) {controls.append(refresh);return load;}
  const manual=element('div');manual.className='academic-toolbar';
  manual.append(academicAction('Request check-in',()=>manualForm(true)),academicAction('Request check-out',()=>manualForm(false)));
  if (admin) manual.append(academicAction('Record staff check-in',()=>manualForm(true,true)),
    academicAction('Record staff check-out',()=>manualForm(false,true)));
  controls.append(manual,refresh);
  async function manualForm(checkIn,recordForStaff=false) {
    const staff = recordForStaff ? (await request(api)).filter(row=>row.id!==account.id) : [];
    const title = (recordForStaff ? 'Record staff ' : 'Request ') + (checkIn ? 'check-in' : 'check-out');
    const form=academicEditor(area,title,
      [...(recordForStaff?['staff']:[]),'punch_time',...(checkIn?['available_until']:[]),'reason'],{},async values=>{
        await mutate(api+(recordForStaff?'/history/'+values.staff:'/requests'),
          {punch:checkIn?'CHECK_IN':'CHECK_OUT',occurredAt:values.punch_time+':00+05:30',
          availableUntil:checkIn?values.available_until:null,reason:values.reason},'POST');
        area.replaceChildren(element('p',recordForStaff?'Staff attendance recorded.':'Submitted for administrator approval.'));
        await load();
      });
    if (recordForStaff) replaceWithSelect(form,'staff',staff.map(row=>academicOption(row.id,row.display_name)));
    form.elements.punch_time.type='datetime-local';
    form.elements.punch_time.value=campusInput(new Date());
    form.elements.reason.required=recordForStaff;form.elements.reason.maxLength=500;
    if(checkIn) {
      form.elements.available_until.type='time';
      if(form.elements.punch_time.value.slice(11,16)<'17:00') form.elements.available_until.value='17:00';
    }
    form.querySelector('button').textContent=recordForStaff?'Record attendance':'Submit request';
    revealEditor(area);
  }
  function review(row) {
    const form=academicEditor(area,'Review '+row.display_name+'’s '+row.punch,['decision','decision_note'],{},async values=>{
      await mutate(api+'/requests/'+row.id,{approved:values.decision==='approve',note:values.decision_note});
      area.replaceChildren(element('p','Decision saved.'));
      await load();
    });
    replaceWithSelect(form,'decision',[academicOption('approve','Approve'),academicOption('decline','Decline')],'approve');
    form.elements.decision_note.required=false;form.elements.decision_note.maxLength=500;
    form.before(element('p',row.requested_time+(row.reason?' · '+row.reason:'')));
    revealEditor(area);
  }
  const sections=element('div'), historyLabel=element('span','My check-in history'), leave=element('div');
  sections.className='staff-availability-sections';
  function detailCard(label, iconName, ...contents) {
    const details=element('details'), summary=element('summary'), icon=element('i'), body=element('div');
    details.className='staff-detail-card';
    icon.className='bi bi-'+iconName;
    icon.setAttribute('aria-hidden','true');
    body.className='staff-detail-content';
    summary.append(icon,label);
    body.append(...contents);
    details.append(summary,body);
    return details;
  }
  const historyItems=[];
  if(admin) historyItems.push(academicAction('My history',()=>{
    historyStaff='';historySignature=undefined;return load();
  }));
  historyItems.push(history);
  const recordedPanel=detailCard(historyLabel,'clock-history',...historyItems);
  const pending=detailCard(element('span',admin?'Manual punch requests':'My manual punch requests'),'clipboard-check',requests);
  pending.open=admin;
  const planned=detailCard(element('span','Planned leave and day-of status'),'calendar-week',leave);
  const loadLeave=availabilityPanel(leave,api.replace('/availability','/academic'),account);
  planned.addEventListener('toggle',()=>{if(planned.open) loadLeave().catch(error=>{status.textContent=error.message;});});
  sections.append(pending,recordedPanel,planned);
  content.append(sections);
  return load;
}
