import React, { useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useDispatch, useSelector } from "react-redux";
import * as categoriesConstants from "../../../constants/categoriesConstants";
import { deleteCategory, fetchCategories } from "../../../actions/categoriesActions";
import swal from "sweetalert";
import PageHeader from "../../../components/ui/PageHeader";
import Button from "../../../components/ui/Button";
import ActionMenu from "../../../components/ui/ActionMenu";
import CollectionView from "../../../components/ui/CollectionView";
import usePageMeta from "../../../lib/usePageMeta";

const AdminCategoriesPage = () => {
  usePageMeta("Categories");
  const navigate = useNavigate();
  const dispatch = useDispatch();
  const token = JSON.parse(localStorage.getItem("jwtToken"));

  const categoriesReducer = useSelector((state) => state.categoriesReducer);
  const [categories, setCategories] = useState(categoriesReducer.categories);
  const [loading, setLoading] = useState(false);

  const deleteCategoryHandler = (category) => {
    swal({
      title: "Are you sure?",
      text: "Once deleted, you will not be able to recover this category!",
      icon: "warning",
      buttons: true,
      dangerMode: true,
    }).then((willDelete) => {
      if (willDelete) {
        deleteCategory(dispatch, category.catId, token).then((data) => {
          if (data.type === categoriesConstants.DELETE_CATEGORY_SUCCESS) {
            setCategories((old) => (old || []).filter((c) => c.catId !== category.catId));
            swal("Category Deleted!", `${category.title} succesfully deleted`, "success");
          } else {
            swal("Category Not Deleted!", `${category.title} not deleted`, "error");
          }
        });
      } else {
        swal(`${category.title} is safe`);
      }
    });
  };

  useEffect(() => {
    if (!localStorage.getItem("jwtToken")) navigate("/");
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    if (categories.length === 0) {
      setLoading(true);
      fetchCategories(dispatch, token).then((data) => {
        setCategories(data.payload);
        setLoading(false);
      });
    }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const columns = [
    { key: "title", header: "Category", render: (c) => <Link to={`/adminQuizzes/?catId=${c.catId}`} className="font-semibold text-qm-primary">{c.title}</Link> },
    { key: "description", header: "Description", render: (c) => c.description || "-" },
    {
      key: "actions", header: "Actions",
      render: (c) => (
        <ActionMenu
          label={`Actions for ${c.title}`}
          actions={[
            { key: "quizzes", label: "View quizzes", ariaLabel: `View quizzes of ${c.title}`, onClick: () => navigate(`/adminQuizzes/?catId=${c.catId}`) },
            { key: "update", label: "Update", ariaLabel: `Update ${c.title}`, onClick: () => navigate(`/adminUpdateCategory/${c.catId}/`) },
            { key: "delete", label: "Delete", danger: true, ariaLabel: `Delete ${c.title}`, onClick: () => deleteCategoryHandler(c) },
          ]}
        />
      ),
    },
  ];

  const addButton = <Button onClick={() => navigate("/adminAddCategory")}>Add Category</Button>;
  return (
    <div>
      <PageHeader title="Categories" subtitle="Group quizzes by subject." actions={addButton} />
      <CollectionView
        storageKey="admin-categories"
        caption="Categories"
        columns={columns}
        items={categories || []}
        getKey={(c) => c.catId}
        loading={loading || !categories}
        emptyTitle="No categories are present"
        emptyText="Try adding some categories."
        emptyAction={addButton}
      />
    </div>
  );
};

export default AdminCategoriesPage;
