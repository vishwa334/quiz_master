// Bundled default illustrations (original artwork, no text inside the images). Shown whenever a content section or
// item has no uploaded image; an administrator's uploaded image replaces them, removing it restores them.
import hero from "./hero.svg";
import college from "./college.svg";
import teacher from "./teacher.svg";
import student from "./student.svg";
import creator from "./creator.svg";
import step1 from "./step-1.svg";
import step2 from "./step-2.svg";
import step3 from "./step-3.svg";
import feature1 from "./feature-1.svg";
import feature2 from "./feature-2.svg";
import feature3 from "./feature-3.svg";
import feature4 from "./feature-4.svg";
import feature5 from "./feature-5.svg";
import feature6 from "./feature-6.svg";
import subject1 from "./subject-1.svg";
import subject2 from "./subject-2.svg";
import subject3 from "./subject-3.svg";
import subject4 from "./subject-4.svg";
import subject5 from "./subject-5.svg";
import subject6 from "./subject-6.svg";
import about from "./about.svg";
import becomeCreator from "./become-creator.svg";
import collegeRegistration from "./college-registration.svg";

export const ILLUSTRATIONS = {
  hero, about, becomeCreator, collegeRegistration,
  audiences: [college, teacher, student, creator],
  steps: [step1, step2, step3],
  features: [feature1, feature2, feature3, feature4, feature5, feature6],
  subjects: [subject1, subject2, subject3, subject4, subject5, subject6],
};

/** Default illustration for position `i` of a list; undefined when the list has no default for it. */
export const defaultFor = (group, i) => (ILLUSTRATIONS[group] || [])[i];
