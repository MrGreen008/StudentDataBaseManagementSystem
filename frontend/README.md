# Vishvaya Public Website

Public website and shared portal frontend for the fictional Vishvaya Institute of Technology demo. The frontend uses HTML, CSS, and JavaScript and needs no package install.

Open `dist/index.html` in a browser. Bootstrap and optional web fonts load from external CDNs. All branch offerings, honors/minors, announcements, metrics, credentials, testimonials, and contacts are demo placeholders; verify them before publishing. Student and faculty bulletins belong in authenticated portals, not on this public page.

## Design notes

Run `node --test frontend/tests` to check portal response handling and student help topic matching.

The authenticated portal runs through Spring Boot. Overview shows festival holidays, exams, and dated academic notices. Attendance has its own subject calendar and live semester totals. Timetable, exams, and results can be browsed by semester. Campus, Light and Dark retain the welcome photography. Portal notice templates open as unpublished drafts.

**Student help** is available after student sign-in. Students can type a question or choose a suggested topic. The chat matches questions to built-in portal guidance and the office directory maintained by administrators. Questions stay in memory in the current portal tab and are cleared on sign-out or a page reload.

- Includes generated, optimized campus and department images under `dist/images`.
- Bootstrap 5.3.9 CSS and Bootstrap Icons load from jsDelivr on the public site and in the shared portal. The carousel runs in the site’s JavaScript.
- The department carousel loops in both directions and supports arrow buttons, keyboard arrows on department cards, wheel scrolling, and touch swipes. The site shows departments from the public API and uses demo data when opened directly from disk.
- Department details include illustrative semester subjects, activities, and study options. The social buttons are demo listings and the WhatsApp placeholder is non-dialable.
- Design references include BCG for image-led browsing and Stepping Stone SSB Academy for prominent course and contact links. Vishvaya uses original artwork, layouts, and fictional content.
