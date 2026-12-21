import React from "react";
import { useSearchParams } from "react-router-dom";
import PublicLayout from "../public/PublicLayout";
import { PageIntro } from "../public/parts";
import LearningBrowser from "../../components/learning/LearningBrowser";
import useLearningHome from "../../components/learning/useLearningHome";
import learningServices from "../../services/learningServices";
import { kindFromWord } from "../../lib/learningRules";

const COPY = {
  TUTORIAL: ["Tutorials", "Step-by-step lessons."],
  BLOG: ["Blogs", "Tips, guides and stories."],
  NOTE: ["PDF notes", "Study notes you can download."],
};

/** /learn/tutorials, /learn/blogs, /learn/notes (kindWord) and /learn/all: searchable Grid | Table of published content. */
const LearnListPage = ({ kindWord }) => {
  const [params] = useSearchParams();
  const k = kindWord ? kindFromWord(kindWord) : null;
  const home = useLearningHome();
  const [title, intro] = k ? COPY[k.value] : ["All learning content", "Tutorials, blogs and PDF notes."];
  return (
    <PublicLayout title={title} description={`${title} on Quiz Master. ${intro}`}>
      <PageIntro title={title} intro={intro} />
      <div className="mx-auto max-w-6xl px-qm-4 py-qm-6">
        <LearningBrowser
          fetcher={learningServices.publicList}
          kind={k ? k.value.toLowerCase() : undefined}
          storageKey={`learn-${k ? k.word : "all"}`}
          categories={(home && home.categories) || []}
          initialQ={params.get("q") || ""}
          initialCategory={params.get("category") || ""}
        />
      </div>
    </PublicLayout>
  );
};
export default LearnListPage;
