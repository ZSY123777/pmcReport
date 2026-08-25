import React from 'react';
import { Route, Routes } from 'react-router-dom';

import Layout from './components/Layout';
import AssistantPage from './pages/assistant/AssistantPage';
import CommandConfigPage from './pages/command-config/CommandConfigPage';
import NotFound from './pages/NotFound/NotFound';

const RoutesComponent = () => {
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route index element={<AssistantPage />} />
        <Route path="config" element={<CommandConfigPage />} />
      </Route>
      <Route path="*" element={<NotFound />} />
    </Routes>
  );
};

export default RoutesComponent;
