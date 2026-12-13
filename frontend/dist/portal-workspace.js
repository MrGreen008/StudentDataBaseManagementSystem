const rolePresentation = {
  STUDENT: {image:'gathering-hall.jpg',alt:'Generated college assembly hall filled with students',caption:'A place to learn. A community to belong to.'},
  FACULTY: {image:'faculty-office.jpg',alt:'Generated faculty office and research workspace',caption:'Guide ideas. Inspire the next generation.'},
  ADMIN: {image:'administration.jpg',alt:'Generated college administration building',caption:'Bring your campus together.'}
};
const noticeTopics = {GENERAL:'General notice',TIMETABLE:'Timetable',EXAM_DATES:'Exam dates',HOLIDAY:'Holiday',
  PRACTICAL:'Practical deadline',EXAM_FORMS:'Exam forms',ACADEMIC_EVENT:'Academic event'};
function setPortalRole(role) {
  const selected = Object.hasOwn(rolePresentation, role) ? role : 'STUDENT';
  const presentation = rolePresentation[selected];
  document.body.dataset.portalRole = selected;
  const address=new URL(location.href);
  address.searchParams.set('role',selected);
  history.replaceState(null,'',address);
  const image = document.querySelector('#portal-photo');
  image.src = '/images/' + presentation.image;
  image.alt = presentation.alt;
  document.querySelector('#portal-caption').textContent = presentation.caption;
  document.querySelector('#login h2').textContent =
    ({STUDENT:'Student sign in',FACULTY:'Faculty sign in',ADMIN:'Administration sign in'})[selected];
  document.querySelectorAll('[data-role]').forEach(button =>
    button.setAttribute('aria-pressed', String(button.dataset.role === selected)));
  const register=document.querySelector('#open-register');
  if(register) register.textContent=selected==='STUDENT'?'New here? Register':'Request '+(selected==='ADMIN'?'administrator':'faculty')+' access';
  const note=document.querySelector('#demo-registration-note');
  if(note) note.textContent=selected==='STUDENT'?'Student registration sends temporary credentials by email.':
    'Staff access requests are reviewed by the portal owner. Sign-in credentials are emailed after approval.';
  const service=document.querySelector('#self-service');
  if(service) {service.hidden=true;service.replaceChildren();}
  document.querySelector('#sign-in-view').hidden=false;
}
document.querySelectorAll('[data-role]').forEach(button =>
  button.addEventListener('click', () => setPortalRole(button.dataset.role)));
setPortalRole(new URLSearchParams(location.search).get('role'));

function fieldLabel(value) {
  const labels = {displayName:'Display name',passwordChangeRequired:'Password change required',
    canPublish:'Publishing access',account_id:'Account',cohort_code:'Cohort',advisor_account_id:'Class adviser',
    course_kind:'Course format',event_on:'Event date',exam_day:'Exam date',topic_name:'Topic',
    max_score:'Max mark',pass_score:'Pass mark',approval_status:'Approval',
    published_at:'Published',expires_at:'Expires',status_label:'Status'};
  return labels[value] || value.replaceAll('_',' ').replace(/([a-z])([A-Z])/g,'$1 $2');
}
function displayValue(key, value) {
  if (value === null || value === undefined) return '—';
  if (typeof value === 'boolean') return value ? 'Yes' : 'No';
  if (key.endsWith('_at') && !Number.isNaN(Date.parse(value))) {
    return new Date(value).toLocaleString('en-IN',{dateStyle:'medium',timeStyle:'short'});
  }
  return String(value);
}
function tableStatus(key,value) {
  if (!['approval_status','exam_status','outcome','state','request_status'].includes(key)) return null;
  const label=String(value).replaceAll('_',' ').toLowerCase();
  const tones={approved:'positive','results published':'positive',pass:'positive',completed:'positive',
    rejected:'negative',declined:'negative',cancelled:'negative',fail:'negative',absent:'negative',
    pending:'waiting',submitted:'waiting','in review':'waiting',scheduled:'waiting'};
  const badge=element('span',label);
  badge.className='table-status '+(tones[label] || 'neutral');
  return badge;
}
function readTableText(label,value) {
  const dialog=element('dialog'), close=element('button','Close');
  dialog.className='table-detail';
  close.type='button';
  close.addEventListener('click',()=>dialog.close());
  dialog.addEventListener('close',()=>dialog.remove(),{once:true});
  dialog.append(element('h3',label),element('p',value),close);
  document.body.append(dialog);
  dialog.showModal();
}
function admissionEnquiriesPanel(content) {
  const api = '/api/staff/admission-enquiries';
  const labels = {NEW:'New',IN_REVIEW:'In review',RESOLVED:'Resolved'};
  const filters = element('div'), details = element('div'), table = element('div');
  const selection = {};
  let rows = [];
  const refresh = academicAction('Refresh enquiries', load);
  const orderLabel = element('label', 'Sort enquiries');
  const order = element('select');
  for (const [value, label] of [['newest','Newest first'],['oldest','Oldest first']]) {
    const option = element('option', label);
    option.value = value;
    order.append(option);
  }
  orderLabel.append(order);
  order.addEventListener('change', draw);
  const toolbar = element('div');
  toolbar.className = 'academic-toolbar';
  toolbar.append(refresh, orderLabel);
  content.append(toolbar, filters, details, table);

  async function load() {
    rows = await request(api);
    draw();
  }

  function draw() {
    const ordered = order.value === 'oldest' ? [...rows].reverse() : rows;
    directoryFilters(filters, ordered, [{key:'status', label:'Status', labels}], selection, filtered=>{
      details.replaceChildren();
      renderTable(table, filtered.map(row=>({...row, status_label:labels[row.status]})), open, {
        fields:['reference','created_at','full_name','programme_of_interest','status_label'],
        actionLabel:'View enquiry',
        emptyMessage:'No admission enquiries match.'
      });
    });
  }

  function open(row) {
    const contact = element('dl');
    const facts = [
      ['Reference', row.reference], ['Received', displayValue('created_at', row.created_at)],
      ['Status', row.status_label], ['Phone', row.phone_number], ['Email', row.email],
      ['Programme of interest', row.programme_of_interest]
    ];
    for (const [label, value] of facts) contact.append(element('dt', label), element('dd', value || '—'));
    const actions = element('div');
    actions.className = 'academic-toolbar';
    details.replaceChildren(element('h4', row.full_name), contact,
      element('h5', 'Message'), element('p', row.message));
    enquiryEmail(details, api + '/' + encodeURIComponent(row.reference) + '/replies', row.email);
    details.append(actions);
    for (const [next, caption] of [['IN_REVIEW','Mark in review'],['RESOLVED','Mark resolved']]) {
      if (next === row.status) continue;
      actions.append(academicAction(caption, async ()=>{
        await mutate(api + '/' + encodeURIComponent(row.reference), {status:next,revision:row.revision});
        await load();
        status.textContent = 'Enquiry marked ' + labels[next].toLowerCase() + '.';
        refresh.focus();
      }));
    }
    actions.append(academicAction('Close enquiry', ()=>{
      details.replaceChildren();
      refresh.focus();
    }));
    revealEditor(details);
    (details.querySelector('textarea') || actions.querySelector('button')).focus({preventScroll:true});
  }
  return load;
}

function enquiryEmail(details, url, recipient) {
  const history = element('div');
  details.append(element('h5', 'Email reply'));
  if (!recipient) {
    details.append(element('p', 'This applicant did not provide an email address. Use the phone number above to follow up.'));
  } else {
    const form = element('form');
    const bodyLabel = element('label', 'Reply to ' + recipient);
    const message = element('textarea');
    message.name = 'message';
    message.required = true;
    message.maxLength = 5000;
    message.rows = 5;
    bodyLabel.append(message);
    const fileLabel = element('label', 'Attach a PDF (optional, up to 5 MB)');
    const file = element('input');
    file.type = 'file';
    file.name = 'file';
    file.accept = 'application/pdf,.pdf';
    fileLabel.append(file);
    const send = element('button', 'Send email');
    send.type = 'submit';
    form.append(bodyLabel, fileLabel, send);
    details.append(form);
    let replyId = crypto.randomUUID();
    form.addEventListener('submit', event=>{
      event.preventDefault();
      void submit(form, async ()=>{
        if (!message.value.trim()) throw new Error('Write a reply before sending.');
        if (file.files[0]?.size > 5 * 1024 * 1024) throw new Error('Choose a PDF of up to 5 MB.');
        const body = new FormData();
        body.set('id', replyId);
        body.set('message', message.value);
        if (file.files[0]) body.set('file', file.files[0]);
        await csrf();
        try {
          await request(url, {method:'POST', headers:{[token.headerName]:token.token}, body});
        } catch (error) {
          await loadHistory();
          throw error;
        }
        form.reset();
        replyId = crypto.randomUUID();
        await loadHistory();
        status.textContent = 'Reply sent by email.';
      });
    });
  }
  details.append(element('h5', 'Reply history'), history);
  async function loadHistory() {
    try {
      const replies = await request(url);
      history.replaceChildren();
      if (!replies.length) history.append(element('p', 'No replies yet.'));
      for (const reply of replies) {
        const entry = element('article');
        const delivery = reply.delivery_status === 'SENT' ? 'Sent' : 'Delivery unconfirmed';
        const timestamp = displayValue(reply.sent_at ? 'sent_at' : 'created_at', reply.sent_at || reply.created_at);
        const body = element('p', reply.message);
        body.style.whiteSpace = 'pre-wrap';
        entry.append(element('strong', [delivery, timestamp, reply.author].filter(Boolean).join(' · ')), body);
        if (reply.attachment_name) entry.append(element('p', 'Attachment: ' + reply.attachment_name));
        history.append(entry);
      }
    } catch (error) {
      history.replaceChildren(element('p', error.message));
    }
  }
  void loadHistory();
}
function renderTable(container, rows, choose, {fields, actionLabel = 'Edit', emptyMessage = 'No records yet.',
    paginate = true, adjustable = false, groupBy, groupBeforeColumns = false} = {}) {
  container.replaceChildren();
  const search = element('input');
  search.type = 'search'; search.placeholder = 'Search records…';
  search.setAttribute('aria-label','Search records');
  const count = element('p'); count.className = 'record-count';
  const wrapper = element('div'); wrapper.className = 'table-scroll';
  wrapper.tabIndex = 0; wrapper.setAttribute('aria-label','Records');
  const table = element('table'), caption = element('caption','Records');
  const columns = fields || [...new Set(rows.flatMap(row => Object.keys(row)))]
    .filter(key => !['created_by','updated_by','created_at','updated_at','id','passwordChangeRequired','canPublish','action_url'].includes(key));
  function columnHeader() {
    const row=element('tr');
    for (const key of columns) {const th=element('th',fieldLabel(key));th.scope='col';row.append(th);}
    if (choose) {const actions=element('th','Actions');actions.scope='col';row.append(actions);}
    return row;
  }
  table.append(caption);
  if (!groupBeforeColumns) table.createTHead().append(columnHeader());
  const body = element('tbody'); table.append(body); wrapper.append(table);
  const empty = element('p'); empty.className='empty-state';
  const navigation=element('nav');
  let pageSize=adjustable?15:10;
  const controls=element('div');
  controls.className='table-controls';
  controls.append(search);
  if (adjustable) {
    const label=element('label','Rows per page'), slider=element('input'), value=element('output',String(pageSize));
    slider.type='range';slider.min=10;slider.max=30;slider.step=5;slider.value=pageSize;
    slider.setAttribute('aria-label','Rows per page');
    slider.addEventListener('input',()=>{pageSize=Number(slider.value);value.textContent=slider.value;draw();});
    label.append(slider,value);controls.append(label);
  }
  function draw() {
    const query = search.value.trim().toLowerCase();
    const filtered = rows.filter(row => Object.values(row).some(value => String(value ?? '').toLowerCase().includes(query)));
    if (paginate) pageRecords(navigation,filtered,drawRows,pageSize);
    else drawRows(filtered);
    empty.textContent = rows.length ? 'No records match your search.' : emptyMessage;
    empty.hidden = filtered.length>0; wrapper.hidden = !filtered.length;
  }
  function drawRows(visible,offset=0,total=visible.length) {
    body.replaceChildren();
    count.textContent=total ? `${offset+1}–${offset+visible.length} of ${total} records` : '0 records';
    let previousGroup;
    for (const row of visible) {
      if (groupBy) {
        const group=groupBy(row);
        if (group!==previousGroup) {
          const heading=element('tr'), cell=element('th',group);
          heading.className='table-group';
          cell.colSpan=columns.length+Number(Boolean(choose));
          heading.append(cell);body.append(heading);
          if (groupBeforeColumns) body.append(columnHeader());
          previousGroup=group;
        }
      }
      const line=element('tr');
      for (const key of columns) {
        const value=displayValue(key,row[key]);
        const cell=element('td'), badge=tableStatus(key,value);
        if (badge) cell.append(badge);
        else if (['summary','explanation','decision_message','review_reason','notes'].includes(key) && value!=='—' && value.length>45) {
          const preview=element('button',value);
          preview.type='button';preview.className='table-preview';preview.title=value;
          preview.setAttribute('aria-label','Read full '+fieldLabel(key).toLowerCase());
          preview.addEventListener('click',()=>readTableText(fieldLabel(key),value));
          cell.append(preview);
        } else {
          const text=element('span',value);
          text.className='table-value';text.title=value;cell.append(text);
        }
        line.append(cell);
      }
      if (choose) {
        const action=element('td');action.className='table-action';
        const label=typeof actionLabel === 'function' ? actionLabel(row) : actionLabel;
        if (label) {
          const edit=element('button',label);
          edit.type='button';
          const description=row.name || row.title || row.login || row.code || row.course || row.student || row.instructor;
          if (description) edit.setAttribute('aria-label',label + ' ' + description);
          edit.addEventListener('click',()=>choose(row));
          action.append(edit);
        }
        line.append(action);
      }
      body.append(line);
    }
  }
  search.addEventListener('input',draw);
  container.append(controls,count,wrapper,empty,navigation); draw();
}
function pageRecords(container,rows,draw,pageSize=10) {
  const pages=Math.ceil(rows.length/pageSize);
  container.className='portal-pagination';
  container.setAttribute('aria-label','Pagination');
  function buttonFor(label,text,index,current=false) {
    const button=element('button',text);
    button.type='button';
    button.setAttribute('aria-label',label);
    if(current) button.setAttribute('aria-current','page');
    button.addEventListener('click',()=>show(index,true));
    return button;
  }
  function show(index,focus=false) {
    container.replaceChildren();
    container.hidden=pages<=1;
    if (pages>1) {
      if (index>0) container.append(buttonFor('Previous page','‹ Previous',index-1));
      const nearby=[...new Set([0,index-1,index,index+1,pages-1])]
        .filter(page=>page>=0 && page<pages).sort((a,b)=>a-b);
      let last=-1;
      for (const page of nearby) {
        if (page>last+1) container.append(element('span','…'));
        container.append(buttonFor('Page '+(page+1),String(page+1),page,page===index));
        last=page;
      }
      if (index+1<pages) container.append(buttonFor('Next page','Next ›',index+1));
    }
    draw(rows.slice(index*pageSize,(index+1)*pageSize),index*pageSize,rows.length);
    if(focus) container.querySelector('[aria-current=page]')?.focus({preventScroll:true});
  }
  show(0);
}
function directoryFilters(container,rows,levels,selection,draw) {
  container.className='academic-toolbar directory-filters';
  function refresh() {
    container.replaceChildren();
    let visible=rows;
    for(const {key,label,show=()=>true,labels={}} of levels) {
      if(!show(selection)) {selection[key]='';continue;}
      const control=element('label',label), select=element('select');
      const any=element('option',label==='Status'?'All statuses':'All '+label.toLowerCase()+'s');
      any.value='';select.append(any);
      const values=[...new Set(visible.map(row=>row[key]).filter(value=>value!=null && value!==''))]
        .map(String).sort((a,b)=>a.localeCompare(b,undefined,{numeric:true}));
      if(!values.includes(selection[key])) selection[key]='';
      for(const value of values) {
        const option=element('option',labels[value] || value);
        option.value=value;select.append(option);
      }
      select.value=selection[key];
      select.setAttribute('aria-label',label);
      select.addEventListener('change',()=>{selection[key]=select.value;refresh();container.querySelectorAll('select')
        .forEach(choice=>{if(choice.dataset.key===key) choice.focus();});});
      select.dataset.key=key;
      control.append(select);container.append(control);
      if(select.value) visible=visible.filter(row=>String(row[key])===select.value);
    }
    draw(visible);
  }
  refresh();
}
function replaceWithSelect(form, field, choices, selected, optional = false) {
  const original=form.elements.namedItem(field);
  if (!original) return;
  const select=element('select'); select.name=field; select.required=!optional;
  const blank=element('option',optional ? 'All / no specific target' : 'Select an option');
  blank.value=''; select.append(blank);
  for(const choice of choices) {
    const option=element('option',choice.label); option.value=choice.value; select.append(option);
  }
  // Keep retired references available while editing historical records.
  if (selected && !choices.some(choice => choice.value === selected)) {
    const previous=element('option',selected + ' (existing reference)');
    previous.value=selected; select.append(previous);
  }
  select.value=selected || '';
  original.replaceWith(select);
}
async function populateReferences(form, row, type) {
  const references={department_code:'departments',program_code:'programs',cohort_code:'cohorts',
    course_code:'courses',term_code:'terms',faculty_code:'faculty',offering_code:'offerings',
    account_id:'accounts',advisor_account_id:'accounts'};
  for(const [field,resource] of Object.entries(references)) {
    if(!form.elements.namedItem(field)) continue;
    if(type==='assignments' && field==='offering_code') continue;
    const url=resource==='accounts'?'/api/admin/accounts':'/api/admin/setup/'+resource;
    let rows=await request(url);
    if(resource==='accounts') rows=rows.filter(account=>account.role===(type==='students' && field==='account_id'?'STUDENT':'FACULTY'));
    if(type==='assignments' && field==='faculty_code') rows=rows.filter(item=>item.active || item.code===row.faculty_code);
    replaceWithSelect(form,field,rows.map(item=>({value:resource==='accounts'?item.id:item.code,
      label:(item.displayName || item.name) + ' · ' + (item.login || item.code)})),row[field],field==='advisor_account_id');
  }
  if (type==='assignments') await assignmentOfferingChoices(form,row);
  if (form.elements.course_kind) {
    replaceWithSelect(form,'course_kind',Object.entries(studentCourseKinds).map(([value,label])=>({value,label})),row.course_kind,true);
  }
  if (form.elements.semester_number) {
    form.elements.semester_number.min='1';
    form.elements.semester_number.max='12';
  }
}
async function assignmentOfferingChoices(form,row) {
  const prefix='/api/admin/setup/';
  const [offerings,courses,departments,cohorts,terms]=await Promise.all(
    ['offerings','courses','departments','cohorts','terms'].map(type=>request(prefix+type)));
  const byCode=items=>new Map(items.map(item=>[item.code,item]));
  const subjects=byCode(courses), groups=byCode(cohorts), periods=byCode(terms);
  const filter=element('select');
  const label=element('label','Course department');
  const all=element('option','All departments');
  all.value='';
  filter.append(all);
  for (const department of departments) {
    const option=element('option',department.name);
    option.value=department.code;
    filter.append(option);
  }
  const field=form.elements.offering_code.closest('label');
  field.firstChild.textContent='Subject, cohort and term';
  label.append(filter);
  field.before(label);
  const original=offerings.find(item=>item.code===row.offering_code);
  filter.value=subjects.get(original?.course_code)?.department_code || '';
  function update(selected) {
    const choices=offerings.filter(item=>(!filter.value || subjects.get(item.course_code)?.department_code===filter.value)
      && (item.code===row.offering_code || (item.active && subjects.get(item.course_code)?.active
        && groups.get(item.cohort_code)?.active && periods.get(item.term_code)?.active)))
      .map(item=>({value:item.code,label:[subjects.get(item.course_code)?.name,groups.get(item.cohort_code)?.name,
        periods.get(item.term_code)?.name,item.code].filter(Boolean).join(' · ')}));
    replaceWithSelect(form,'offering_code',choices,selected);
  }
  filter.addEventListener('change',()=>update(''));
  update(row.offering_code);
}
async function overviewPanel(container, account, existing) {
  const section=existing || element('section'); section.className='overview-panel';
  section.replaceChildren();
  section.refresh=()=>overviewPanel(container,account,section);
  section.append(element('h3','Overview'));
  const banner=element('div'); banner.className='dashboard-banner';
  const image=element('img'); image.src='/images/'+rolePresentation[account.role].image; image.alt=rolePresentation[account.role].alt;
  const text=element('div');
  text.append(element('p',new Date().toLocaleDateString('en-IN',{weekday:'long',day:'numeric',month:'long'})),
    element('h4','Welcome, '+account.displayName),element('p',account.role==='STUDENT'?'Your academic profile and campus updates, in one place.':
      account.role==='FACULTY'?'Your teaching assignments and updates from campus.':'Manage your college community and keep everyone informed.'));
  if(account.role!=='STUDENT') text.append(element('p','Username · '+account.login));
  banner.append(image,text); section.append(banner);
  const inbox=await request('/api/portal/notices');
  section.append(element('h4','Latest notices'));
  if(!inbox.length) section.append(element('p','No new notices for your account.'));
  else paginatedNoticeCards(section,inbox);
  if(!existing) container.append(section);
}
function paginatedNoticeCards(container,notices) {
  const cards=element('div'), pages=element('nav');
  container.append(cards,pages);
  pageRecords(pages,notices,rows=>cards.replaceChildren(...rows.map(noticeCard)));
}
function noticeCard(notice) {
  const article=element('article'); article.className='inbox-notice';
  const topic=noticeTopics[notice.topic] || noticeTopics.GENERAL;
  article.append(element('small',topic+' · '+(notice.event_on ? academicDayLabel(notice.event_on) : displayValue('published_at',notice.published_at))),
    element('h4',notice.title),element('p',notice.summary));
  article.append(element('small',notice.approval_status+(notice.published?' · Published':' · Unpublished')));
  if(notice.attachment_name) {
    const download=element('a','Download '+notice.attachment_name);
    download.href='/api/portal/notices/'+notice.id+'/attachment';
    download.className='document-link';
    article.append(download);
  }
  return article;
}
async function portalNoticeTools(container, account) {
  const section=element('section'); section.append(element('h3','Portal notices'));
  const add=element('button','Create portal notice'); add.type='button';
  const area=element('div'), list=element('div');
  const admin=account.role==='ADMIN';
  async function edit(row={}) {
    const cohorts=await request(admin?'/api/admin/setup/cohorts':'/api/faculty/dashboard');
    const targets=admin?await request('/api/admin/accounts'):[];
    const fields=['title','summary','topic','event_on','audience','cohort_code','account_id','published','published_at','expires_at'];
    const id=row.id || crypto.randomUUID();
    const form=editor(fields,{audience:'STUDENT',published_at:new Date().toISOString(),...row},async body=>{
      const url = '/api/staff/portal-notices/' + id;
      const notice = {title:body.title,summary:body.summary,topic:body.topic,audience:body.audience,
        eventOn:body.event_on || null,clearEventDate:!body.event_on,
        cohortCode:body.cohort_code || null,accountId:body.account_id || null,published:body.published,
        publishedAt:new Date(body.published_at).toISOString(),expiresAt:body.expires_at?new Date(body.expires_at).toISOString():null};
      if(attachment.files.length) {
        await csrf();
        const data=new FormData();
        data.append('notice',new Blob([JSON.stringify(notice)],{type:'application/json'}));
        data.append('file',attachment.files[0]);
        await request(url,{method:'PUT',headers:{[token.headerName]:token.token},body:data});
      } else await mutate(url,notice);
      await load();
    });
    replaceWithSelect(form,'topic',Object.entries(noticeTopics).map(([value,label])=>({value,label})),row.topic || 'GENERAL');
    const attachment=element('input');attachment.type='file';attachment.accept='.pdf,application/pdf';
    const attachmentLabel=element('label','Optional official document · PDF, up to 5 MB');
    attachmentLabel.append(attachment);form.insertBefore(attachmentLabel,form.querySelector('button'));
    const actions=element('div'), cancel=element('button','Cancel');
    actions.className='form-actions';cancel.type='button';cancel.className='secondary-action';
    cancel.addEventListener('click',()=>{area.hidden=true;area.replaceChildren();add.focus();});
    actions.append(form.querySelector('button'),cancel);form.append(actions);
    if(row.attachment_name) form.insertBefore(element('p','Attached: '+row.attachment_name),attachmentLabel);
    if(!admin) form.elements.published.closest('label').firstChild.textContent='Submit for administrator approval';
    replaceWithSelect(form,'audience',(admin?['STUDENT','FACULTY','ADMIN']:['STUDENT']).map(value=>({value,label:value})),row.audience || 'STUDENT');
    replaceWithSelect(form,'cohort_code',[...new Map(cohorts.map(item=>[admin?item.code:item.cohort_code,
      {value:admin?item.code:item.cohort_code,label:(admin?item.name:item.cohort) || item.cohort_code}])).values()],row.cohort_code,admin);
    replaceWithSelect(form,'account_id',targets.map(item=>({value:item.id,label:item.displayName+' · '+item.login})),row.account_id,true);
    if(!admin) form.elements.account_id.closest('label').hidden=true;
    function audienceChanged() {
      const student=form.elements.audience.value==='STUDENT';
      form.elements.cohort_code.closest('label').hidden=!student;
      if(!student) form.elements.cohort_code.value='';
      replaceWithSelect(form,'account_id',targets.filter(item=>item.role===form.elements.audience.value)
        .map(item=>({value:item.id,label:item.displayName+' · '+item.login})),form.elements.account_id.value,true);
      if(!admin) form.elements.account_id.closest('label').hidden=true;
    }
    form.elements.audience.addEventListener('change',audienceChanged);audienceChanged();
    const templates=element('select');
    templates.setAttribute('aria-label','Notice template');
    for(const title of ['Write a notice','Exam forms open – Semester 2','Final-year graduation seminar']) {
      const option=element('option',title);option.value=title;templates.append(option);
    }
    templates.addEventListener('change',()=>{
      if(templates.selectedIndex === 0) return;
      form.elements.title.value=templates.value;
      form.elements.summary.value=templates.selectedIndex===1
        ? 'Draft example. Add the verified application dates, eligibility and submission instructions before publishing.'
        : 'Draft example. Add the confirmed seminar date, venue and graduating cohort before publishing.';
      form.elements.published.checked=false;
      form.elements.topic.value=templates.selectedIndex===1?'EXAM_FORMS':'ACADEMIC_EVENT';
    });
    area.hidden=false; area.replaceChildren(element('h4',row.id?'Edit portal notice':'New portal notice'),
      element('p','Choose a template to start a draft, then verify the details and select recipients.'),templates,form);revealEditor(area);
  }
  async function load() {
    area.hidden=true;
    const rows=await request('/api/staff/portal-notices');
    renderTable(list,rows,row=>{
      if(admin && row.approval_status==='PENDING') review(row);
      else edit(row).catch(error=>{status.textContent=error.message;});
    },{
      fields:['title','summary','audience','approval_status','published_at','attachment_name'],
      actionLabel:row=>admin && row.approval_status==='PENDING'?'Review':'Edit'
    });
  }
  function review(row) {
    const controls=element('div');
    controls.className='academic-toolbar';
    if(row.attachment_name) {
      const link=element('a','Download attachment');
      link.href='/api/portal/notices/'+row.id+'/attachment';controls.append(link);
    }
    for(const approved of [true,false]) {
      controls.append(academicAction(approved?'Approve publication':'Reject submission',async()=>{
        await mutate('/api/admin/notices/'+row.id+'/review',{revision:row.revision,approved},'POST');
        await load();
      }));
    }
    controls.append(academicAction('Edit',()=>edit(row)),academicAction('Cancel',()=>{
      area.hidden=true;area.replaceChildren();
    }));
    area.replaceChildren(element('h4',row.title),element('p',row.summary),controls);
    area.hidden=false;
    revealEditor(area);
  }
  add.addEventListener('click',()=>edit().catch(error=>{status.textContent=error.message;}));
  section.append(element('p',admin?'Choose a role, cohort or individual recipient. These notices stay inside the portals.':
    'Administrators can see your submissions for review. Students in the selected cohort can see the notice after approval.'),add,area,list);
  section.refresh=load;
  container.append(section);await load();
}
