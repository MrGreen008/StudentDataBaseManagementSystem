const admissionDialog = document.querySelector('#admission-dialog');
const departmentDialog = document.querySelector('#department-dialog');
document.querySelectorAll('[data-admission]').forEach((button) => button.addEventListener('click', () => admissionDialog.showModal()));
document.querySelectorAll('#admission-dialog .dialog-close').forEach((button) => button.addEventListener('click', () => admissionDialog.close()));
document.querySelector('#admission-notices')?.addEventListener('click', () => admissionDialog.close());
admissionDialog.addEventListener('click', (event) => { if (event.target === admissionDialog) admissionDialog.close(); });
document.querySelectorAll('#department-dialog .dialog-close').forEach((button) => button.addEventListener('click', () => departmentDialog.close()));
departmentDialog.addEventListener('click', (event) => { if (event.target === departmentDialog) departmentDialog.close(); });

const helpPanel = document.querySelector('#help-panel');
const helpToggle = document.querySelector('#help-toggle');
const helpAnswer = document.querySelector('#help-answer');
const helpReplies = {
  admissions:'Use the Admission enquiry button. A verified office phone will be added before launch.',
  scholarships:'Scholarship announcements will appear in the public Campus Desk. Verified office contacts will be added before launch.',
  programmes:'Browse the BTech carousel and select a branch for its concept snapshot and proposed honours/minors.',
  student:'Sign in to the student portal to view your academic profile or open Student requests to request a bona fide certificate.'
};
helpToggle.addEventListener('click', () => { helpPanel.hidden = !helpPanel.hidden; helpToggle.setAttribute('aria-expanded', String(!helpPanel.hidden)); });
document.querySelector('#help-close').addEventListener('click', () => { helpPanel.hidden = true; helpToggle.setAttribute('aria-expanded','false'); });
document.querySelectorAll('[data-help]').forEach((button) => button.addEventListener('click', () => {
  helpAnswer.textContent = helpReplies[button.dataset.help];
  helpAnswer.hidden = false;
}));
const pathways = {
  cse: {title:'Computer Science & Engineering', description:'Computing foundations, software systems, and collaborative product projects.', honors:['Artificial intelligence and machine learning','Data science and analytics','Full-stack software development'], minors:['Cybersecurity foundations','Internet of Things','Cloud and distributed systems']},
  ct: {title:'Computer Technology', description:'Software platforms, data systems, and practical product engineering.', honors:['AI and machine learning','Full-stack development','Big data systems'], minors:['Cybersecurity','Cloud computing','Internet of Things']},
  it: {title:'Information Technology', description:'Networks, digital services, security, and dependable information systems.', honors:['Data science and machine learning','Cybersecurity','Application engineering'], minors:['Business analytics','Cloud infrastructure','Internet of Things']},
  aiml: {title:'Artificial Intelligence & Machine Learning', description:'Machine learning, intelligent applications, and responsible AI practice.', honors:['Deep learning','Computer vision','Natural language processing'], minors:['Robotics','Embedded systems','Data engineering']},
  aids: {title:'Artificial Intelligence & Data Science', description:'Data modelling, analytics, and evidence-led decision systems.', honors:['Data science and machine learning','Big data analytics','Applied AI'], minors:['Geospatial analytics','Fintech analytics','Healthcare data systems']},
  ece: {title:'Electronics & Communication', description:'Circuits, connected devices, communication systems, and embedded design.', honors:['VLSI design','Wireless communication','Computer vision and automation'], minors:['AI and machine learning','Cybersecurity','Data science']},
  eee: {title:'Electrical & Electronics', description:'Energy systems, electrical machines, control, and automation.', honors:['Renewable energy systems','Microgrid technology','Industrial automation'], minors:['Electric vehicles','Internet of Things','Embedded systems']},
  me: {title:'Mechanical Engineering', description:'Product design, manufacturing, materials, and mobility systems.', honors:['Advanced industrial robotics','Additive manufacturing','Thermal and energy systems'], minors:['Mechatronics','Electric vehicles','Computer-aided engineering']},
  ce: {title:'Civil Engineering', description:'Structures, infrastructure, geospatial tools, and sustainable built environments.', honors:['Construction technology','Remote sensing and GIS','Sustainable infrastructure'], minors:['Structural design','Water resources','Project management']},
  chem: {title:'Chemical Engineering', description:'Process design, materials, energy, and resource-conscious production.', honors:['Process intensification','Materials engineering','Clean energy processes'], minors:['Environmental engineering','Industrial safety','Process data analytics']},
  robotics: {title:'Robotics & Automation', description:'Robotic systems, sensing, motion control, and industrial automation.', honors:['Robotic systems','Autonomous mobile robots','Machine vision'], minors:['Control systems','Embedded computing','Artificial intelligence']},
  design: {title:'Computer Science & Design', description:'Human-centred computing, interaction, and digital product design.', honors:['Interaction design','Visual computing','Digital product engineering'], minors:['Artificial intelligence','Product management','Digital media']}
};

function fillList(elementId, values) {
  const list = document.getElementById(elementId);
  list.replaceChildren(...values.map((value) => { const item = document.createElement('li'); item.textContent = value; return item; }));
}

const departmentStudy = {
  cse: ['Engineering mathematics, Programming fundamentals|Object-oriented programming, Digital logic|Data structures, Discrete mathematics|Databases, Operating systems|Computer networks, Software engineering|Cloud computing, Information security|Distributed systems, Computing electives|Capstone, Software product delivery', 'Coding club, campus hackathon, software studio visits'],
  ct: ['Computational thinking, Engineering physics|Object-oriented programming, Digital systems|Data structures, Web programming|Database systems, Computer architecture|Software platforms, Networks|Mobile applications, Cloud engineering|Product development, Platform security|Capstone, Platform integration', 'Application-building club, developer meetups, product lab visits'],
  it: ['Programming, Engineering mathematics|Digital systems, Web foundations|Data structures, Computer organisation|Databases, Network fundamentals|Information security, Web services|Cloud infrastructure, Network administration|DevOps, Enterprise systems|IT services capstone, Professional practice', 'Cybersecurity workshops, networking labs, data centre visits'],
  aiml: ['Calculus, Python programming|Linear algebra, Object-oriented programming|Probability, Data structures|Statistical learning, Data engineering|Machine learning, Optimisation|Deep learning, Computer vision|Natural language processing, Responsible AI|Applied AI capstone, Model deployment', 'AI reading group, hackathons, research lab demonstrations'],
  aids: ['Calculus, Programming foundations|Linear algebra, Data literacy|Probability, Data structures|Statistical inference, Databases|Machine learning, Visual analytics|Data engineering, Big data systems|Applied analytics, Data governance|Data science capstone, Research methods', 'Data challenges, visualisation club, analytics studio visits'],
  ece: ['Engineering physics, Circuit fundamentals|Electronic devices, Engineering mathematics|Analogue electronics, Digital logic|Signals and systems, Microcontrollers|Communication systems, Electromagnetics|Embedded systems, VLSI fundamentals|Wireless networks, RF design|Electronics capstone, Prototyping', 'Circuit prototyping club, radio workshops, test lab visits'],
  eee: ['Circuit fundamentals, Engineering mathematics|Electrical materials, Applied physics|Electrical machines, Analogue circuits|Power systems, Digital control|Power electronics, Measurements|Electric drives, Renewable energy|Grid protection, Smart grids|Energy systems capstone, Industrial practice', 'Energy projects, electric vehicle team, power facility visits'],
  me: ['Engineering drawing, Applied mechanics|Materials science, Workshop practice|Strength of materials, Thermodynamics|Fluid mechanics, Manufacturing processes|Machine design, Heat transfer|CAD and CAM, Industrial engineering|Mechatronics, Advanced manufacturing|Mechanical design capstone, Industrial training', 'Robotics team, prototype competitions, manufacturing plant visits'],
  ce: ['Engineering drawing, Applied mechanics|Surveying fundamentals, Building materials|Structural mechanics, Geomatics|Geotechnical engineering, Hydraulics|Concrete design, Transportation engineering|Steel structures, Environmental engineering|Construction management, Infrastructure design|Civil engineering capstone, Site practice', 'Survey camp, bridge model contest, construction site visits'],
  chem: ['Engineering chemistry, Mathematics|Materials science, Computing fundamentals|Process calculations, Fluid mechanics|Chemical thermodynamics, Heat transfer|Mass transfer, Reaction engineering|Process control, Plant safety|Process design, Sustainable production|Chemical plant design capstone, Industrial practice', 'Process safety workshops, pilot plant demonstrations, industry visits'],
  robotics: ['Programming, Engineering mechanics|Circuits, Engineering drawing|Sensors, Dynamics|Embedded systems, Control theory|Robot kinematics, Machine vision|Motion planning, Industrial automation|Autonomous systems, Human–robot interaction|Robotics capstone, Prototype testing', 'Robotics club, autonomy challenges, automation lab visits'],
  design: ['Programming, Visual thinking|Interaction foundations, Digital media|Data structures, Design research|Databases, Interface prototyping|Human–computer interaction, Web development|Usability engineering, Visual computing|Design systems, Accessible products|Digital product capstone, Portfolio studio', 'Design jams, accessibility workshops, product studio visits']
};

const imaging = {
  cse:'computing',ct:'computer-technology',it:'information-technology',design:'design',
  aiml:'applied-ai',aids:'data-science',ece:'electronics',eee:'electrical',
  me:'mechanical',robotics:'robotics',ce:'civil',chem:'chemical'
};
function departmentImage(code) {
  return Object.hasOwn(imaging, code) ? `images/department-${imaging[code]}.jpg` : 'images/engineering-lab.jpg';
}

function showDepartment(department) {
  const item = Object.hasOwn(pathways, department.code) ? pathways[department.code] : null;
  const study = Object.hasOwn(departmentStudy, department.code) ? departmentStudy[department.code] : null;
  document.querySelector('#department-title').textContent = department.name;
  document.querySelector('#department-description').textContent = item?.description ?? 'Contact Admissions for programme details.';
  const image = document.querySelector('#department-image');
  image.src = departmentImage(department.code);
  image.alt = `Generated engineering workspace concept for ${department.name}`;
  fillList('honours-list', item?.honors ?? []);
  fillList('minors-list', item?.minors ?? []);
  document.querySelector('.pathway-columns').hidden = !item;
  const curriculum = document.querySelector('#department-curriculum');
  curriculum.hidden = !study;
  fillList('semester-list', study ? study[0].split('|') : []);
  document.querySelector('#department-activities').textContent = study?.[1] ?? '';
  departmentDialog.showModal();
}

const carousel = document.querySelector('#program-carousel');
const previous = document.querySelector('#program-prev');
const next = document.querySelector('#program-next');
const programStatus = document.querySelector('#program-status');
const demoDepartments = Object.entries(pathways).map(([code,item]) => ({code,name:item.title}));
let departments = [];
let currentDepartment = 0;
let wheelStepTime = -Infinity;
let swipeStart;

function renderDepartments() {
  const cards = document.createDocumentFragment();
  for (let offset = 0; offset < Math.min(departments.length, 3); offset++) {
    const item = departments[(currentDepartment + offset) % departments.length];
    const details = Object.hasOwn(pathways, item.code) ? pathways[item.code] : null;
    const card = document.createElement('button');
    card.type = 'button';
    card.className = 'program-card card text-start';
    card.dataset.department = item.code;
    const photo = document.createElement('img');
    photo.src = departmentImage(item.code);
    photo.alt = '';
    photo.loading = 'lazy';
    const content = document.createElement('span');
    content.className = 'program-content';
    const title = document.createElement('strong');
    title.textContent = item.name;
    const summary = document.createElement('span');
    summary.className = 'program-preview';
    summary.textContent = details?.description ?? 'See programme details.';
    const action = document.createElement('span');
    action.className = 'program-action';
    action.textContent = 'Explore programme →';
    content.append(title, summary, action);
    card.append(photo, content);
    card.addEventListener('click', () => showDepartment(item));
    cards.append(card);
  }
  carousel.replaceChildren(cards);
  previous.disabled = next.disabled = departments.length < 2;
  programStatus.textContent = departments.length ? `${currentDepartment + 1} / ${departments.length}` : '';
}

function moveDepartment(direction) {
  if (departments.length < 2) return;
  carousel.dataset.slide = direction > 0 ? 'next' : 'previous';
  currentDepartment = (currentDepartment + direction + departments.length) % departments.length;
  renderDepartments();
}
previous.addEventListener('click', () => moveDepartment(-1));
next.addEventListener('click', () => moveDepartment(1));
carousel.addEventListener('keydown', event => {
  if (!['ArrowLeft','ArrowRight'].includes(event.key)) return;
  event.preventDefault();
  moveDepartment(event.key === 'ArrowRight' ? 1 : -1);
  carousel.querySelector('button')?.focus({preventScroll:true});
});
carousel.addEventListener('wheel', event => {
  if (departments.length < 2 || event.ctrlKey || !event.cancelable) return;
  const delta = Math.abs(event.deltaX) > Math.abs(event.deltaY) ? event.deltaX : event.deltaY;
  if (!delta) return;
  event.preventDefault();
  if (performance.now() - wheelStepTime < 380) return;
  wheelStepTime = performance.now();
  moveDepartment(Math.sign(delta));
}, {passive:false});
carousel.addEventListener('touchstart', event => {
  if (event.touches.length !== 1) { swipeStart = undefined; return; }
  const {clientX, clientY} = event.touches[0];
  swipeStart = {clientX, clientY};
}, {passive:true});
carousel.addEventListener('touchcancel', () => { swipeStart = undefined; });
carousel.addEventListener('touchend', event => {
  if (!swipeStart) return;
  const x = event.changedTouches[0].clientX - swipeStart.clientX;
  const y = event.changedTouches[0].clientY - swipeStart.clientY;
  swipeStart = undefined;
  if (Math.abs(x) < 40 || Math.abs(x) <= Math.abs(y)) return;
  if (event.cancelable) event.preventDefault();
  moveDepartment(x < 0 ? 1 : -1);
});

document.querySelectorAll('[data-demo-channel]').forEach(button => button.addEventListener('click', () => {
  document.querySelector('#demo-channel-status').textContent =
    `${button.dataset.demoChannel} is a demo listing. Use the admission enquiry form to get in touch.`;
}));

document.querySelector('#mobile-menu').addEventListener('click', () => document.querySelector('#main-nav').classList.toggle('nav-open'));
document.querySelectorAll('#main-nav a').forEach((link) => link.addEventListener('click', (event) => {
  const parentItem = link.parentElement;
  const isTopLevelMenu = parentItem.classList.contains('nav-item') && parentItem.classList.contains('has-menu');
  if (isTopLevelMenu && window.matchMedia('(max-width: 760px)').matches) {
    event.preventDefault();
    parentItem.classList.toggle('mobile-open');
  } else {
    document.querySelector('#main-nav').classList.remove('nav-open');
    document.querySelectorAll('.nav-item.mobile-open').forEach((item) => item.classList.remove('mobile-open'));
  }
}));

async function requestJson(url, options) {
  const response = await fetch(url, options);
  const payload = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(payload.detail || 'The request could not be completed.');
  return payload;
}

async function loadPublicAnnouncements() {
  const track = document.querySelector('#announcement-track');
  if (location.protocol === 'file:') return;
  track.replaceChildren();
  try {
    const items = await requestJson('/api/public/announcements');
    track.replaceChildren(...items.map((notice) => {
      const card = document.createElement('article');
      card.className = 'announcement-card';
      const tag = document.createElement('span');
      tag.className = `announcement-tag ${notice.category === 'ADMISSIONS' ? 'tag-orange' : notice.category === 'SCHOLARSHIPS' ? 'tag-blue' : notice.category === 'CAMPUS EVENT' ? 'tag-green' : 'tag-violet'}`;
      tag.textContent = notice.category;
      const title = document.createElement('h3');
      title.textContent = notice.title;
      const summary = document.createElement('p');
      summary.textContent = notice.summary;
      card.append(tag, title, summary);
      if (notice.actionLabel) {
        const action = document.createElement('a');
        action.textContent = notice.actionLabel;
        action.href = typeof notice.actionUrl === 'string' && notice.actionUrl.startsWith('#') ? notice.actionUrl : '#announcements';
        card.append(action);
      }
      return card;
    }));
  } catch {
    track.textContent = 'Announcements are temporarily unavailable.';
  }
}

async function loadCollegeOverview() {
  try {
    const profile = await requestJson('/api/public/overview');
    Object.entries(profile).forEach(([key, value]) => {
      const metric = document.querySelector(`[data-metric="${key}"]`);
      if (metric && Number.isFinite(Number(value))) metric.textContent = Number(value).toLocaleString('en-IN');
    });
  } catch {
    // Keep the static demo values as a graceful offline preview.
  }
}

async function loadDepartmentNames() {
  if (location.protocol === 'file:') {
    departments = demoDepartments;
  } else {
    try {
      departments = await requestJson('/api/public/departments');
    } catch {
      carousel.textContent = 'Departments are temporarily unavailable.';
      return;
    }
  }
  renderDepartments();
  if (!departments.length) carousel.textContent = 'No programmes are currently listed.';
}

const enquiryForm = document.querySelector('#enquiry-form');
enquiryForm?.addEventListener('submit', async (event) => {
  event.preventDefault();
  const status = document.querySelector('#enquiry-status');
  const submit = enquiryForm.querySelector('[type="submit"]');
  const values = Object.fromEntries(new FormData(enquiryForm).entries());
  values.privacyConsent = enquiryForm.elements.privacyConsent.checked;
  status.textContent = 'Sending your enquiry…';
  submit.disabled = true;
  try {
    const receipt = await requestJson('/api/public/enquiries', {
      method: 'POST',
      headers: {'Content-Type':'application/json'},
      body: JSON.stringify(values)
    });
    status.textContent = `${receipt.message} Reference: ${receipt.reference}. Received: ${receipt.receivedAtDisplay}`;
    enquiryForm.reset();
  } catch (error) {
    status.textContent = error.message === 'Failed to fetch'
      ? 'The enquiry service is unavailable. Start the Vishvaya application and try again.'
      : error.message;
  } finally {
    submit.disabled = false;
  }
});

void loadPublicAnnouncements();
void loadCollegeOverview();
void loadDepartmentNames();
