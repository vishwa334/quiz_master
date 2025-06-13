import { Spinner } from "reactstrap";


const Loader = () => {
  return (
          <Spinner
        className="m-5 absolute top-[291px] left-[680px]"
        color="primary"
      >
        Loading...
      </Spinner>
  );
};

export default Loader;
