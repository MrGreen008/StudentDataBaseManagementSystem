# Vishvaya Public Website

Release 1 public website for the fictional Vishvaya Institute of Technology demo. It uses plain HTML, CSS, and JavaScript and needs no package install.

Open `dist/index.html` in a browser. Bootstrap and optional web fonts load from external CDNs. All branch offerings, honors/minors, announcements, metrics, credentials, testimonials, and contacts are demo placeholders; verify them before publishing. Student and faculty bulletins belong in authenticated portals, not on this public page.

## Design notes

Run `node --test frontend/tests` to check portal response handling and student help topic matching.

The authenticated portal runs through Spring Boot. Overview shows festival holidays, exams, and dated academic notices. Attendance has its own subject calendar and live semester totals. Timetable, exams, and results can be browsed by semester. Campus, Light and Dark retain the welcome photography. Portal notice templates open as unpublished drafts.

**Student help** is available after student sign-in. Students can type a question or choose a suggested topic. The chat matches questions to built-in portal guidance and the office directory maintained by administrators. Questions stay in memory in the current portal tab and are cleared on sign-out or a page reload.

- Includes generated, optimized campus and department images under `dist/images`.
- Bootstrap 5.3.9 CSS and JavaScript are loaded from the official jsDelivr CDN; an internet connection is needed for Bootstrap and the optional web fonts.
- The 12-card department carousel supports arrow controls, horizontal scrolling, and vertical mouse-wheel scrolling while hovered. Selecting a department opens proposed honours and minors.
- Scroll reveals, hover lift, dropdown navigation, the admission dialog, and the responsive layout are interactive.
- Reference inspiration: YCCE, IIT Bombay/Delhi, IIM Ahmedabad/Bangalore, and NMIMS. The page uses original layout and wording; all institution-specific content is fictional sample copy.
