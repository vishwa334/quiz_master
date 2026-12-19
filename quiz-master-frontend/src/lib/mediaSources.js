import creatorServices from "../services/creatorServices";
import siteContentServices from "../services/siteContentServices";
import learningServices from "../services/learningServices";

/** The image library of each workspace kind (PLATFORM admin, CREATOR own images, COLLEGE staff: the college's images). */
export const MEDIA = {
  PLATFORM: { listMedia: siteContentServices.listMedia, uploadMedia: siteContentServices.uploadMedia },
  CREATOR: { listMedia: creatorServices.listMedia, uploadMedia: creatorServices.uploadMedia },
  COLLEGE: { listMedia: learningServices.listOrgMedia, uploadMedia: learningServices.uploadOrgMedia },
};
